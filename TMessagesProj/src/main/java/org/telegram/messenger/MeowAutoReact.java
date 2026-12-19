package org.telegram.messenger;

import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Random;

/**
 * MeowGram: automatic reaction on every new incoming message in chats where
 * the user enabled it (per-dialog config in MeowSettings.autoReact).
 *
 * Fixes (audit 2026-12-19, A1-A8): sends go through one global queue with a
 * minimum spacing and a per-minute cap, albums react once, FLOOD_WAIT pauses
 * the queue, the config / open-chat state / already-reacted state are all
 * re-checked right before sending (a manual reaction made while waiting is
 * never overwritten), only reactions allowed in the chat (and premium ones
 * only for premium users) are picked, and a message is marked handled only
 * after the server confirms. Silent on any other failure.
 */
public class MeowAutoReact {

    private static final boolean[] initialized = new boolean[UserConfig.MAX_ACCOUNT_COUNT];
    private static final Random random = new Random();

    // Global send queue (A2): one reaction every SPACING_MS at most, and at
    // most MAX_PER_MINUTE in any rolling minute, across all chats/accounts.
    private static final long SPACING_MS = 2500;
    private static final int MAX_PER_MINUTE = 20;
    private static final int MAX_QUEUE = 100;
    private static final ArrayDeque<Job> queue = new ArrayDeque<>();
    private static final ArrayDeque<Long> sentTimes = new ArrayDeque<>();
    private static boolean pumpScheduled;
    private static long lastSendAt;
    private static long floodUntil;

    // Messages already reacted to (marked only after server success, A4) and
    // messages currently queued/in flight. Bounded LRU: evict eldest only.
    private static final int HANDLED_CAP = 2000;
    private static final LinkedHashMap<String, Boolean> handled = new LinkedHashMap<>();
    private static final HashSet<String> pending = new HashSet<>();
    // Albums already reacted to (A2): grouped_id per account+dialog.
    // An album is only "handled" after a successful send; while its job is
    // queued/in flight it sits in pendingAlbums, so a dropped or failed
    // job does not block reacting to the album forever.
    private static final LinkedHashMap<String, Boolean> handledAlbums = new LinkedHashMap<>();
    private static final HashSet<String> pendingAlbums = new HashSet<>();

    // Open-chat state (A6): volatile + topic-aware, set from ChatActivity
    // onResume/onPause. NotificationsController.openedDialogId is updated via
    // a queue without volatile and has no topic getter, so we keep our own.
    private static volatile long openedDialogId;
    private static volatile long openedTopicId;
    private static volatile int openedAccount = -1;

    private static class Job {
        final int account;
        final long dialogId;
        final int msgId;
        final long groupedId;
        final MessageObject message; // kept to re-check "already reacted" (A1)
        long earliestAt;
        int floodRetries;

        Job(int account, long dialogId, MessageObject message) {
            this.account = account;
            this.dialogId = dialogId;
            this.message = message;
            this.msgId = message.getId();
            this.groupedId = message.messageOwner != null ? message.messageOwner.grouped_id : 0;
            int delaySec = MeowSettings.effectiveAutoReactDelaySec(account, dialogId);
            this.earliestAt = System.currentTimeMillis() + delaySec * 1000L
                    + (delaySec > 0 ? random.nextInt(500) : 0);
        }

        String key() {
            return account + ":" + dialogId + ":" + msgId;
        }

        String albumKey() {
            return account + ":" + dialogId + ":" + groupedId;
        }
    }

    private MeowAutoReact() {
    }

    /** Called from ChatActivity onResume/onPause (A6). */
    public static void setOpenedChat(int account, long dialogId, long topicId) {
        openedAccount = account;
        openedDialogId = dialogId;
        openedTopicId = topicId;
    }

    public static void clearOpenedChat(int account, long dialogId) {
        if (openedAccount == account && openedDialogId == dialogId) {
            openedDialogId = 0;
            openedTopicId = 0;
        }
    }

    private static boolean isChatOpen(int account, long dialogId, MessageObject message) {
        if (openedAccount == account && openedDialogId == dialogId) {
            // Topic-aware when the message belongs to a forum topic: a
            // different open topic does not count as "this chat is open".
            try {
                long topicId = message != null && message.messageOwner != null
                        ? MessageObject.getTopicId(account, message.messageOwner,
                                MessagesController.getInstance(account).isForum(dialogId))
                        : 0;
                if (topicId == 0 || openedTopicId == 0 || topicId == openedTopicId) {
                    return true;
                }
                return false;
            } catch (Exception ignored) {
                return true;
            }
        }
        // Fallback to the official value (e.g. bubble / sidebar chats).
        try {
            return NotificationsController.getInstance(account).getOpenedDialogId() == dialogId;
        } catch (Exception ignored) {
            return false;
        }
    }

    public static synchronized void ensureInit(final int account) {
        if (account < 0 || account >= initialized.length || initialized[account]) {
            return;
        }
        initialized[account] = true;
        NotificationCenter.getInstance(account).addObserver((id, acc, args) -> {
            try {
                if (id != NotificationCenter.didReceiveNewMessages || args == null || args.length < 4) {
                    return;
                }
                long dialogId = (Long) args[0];
                @SuppressWarnings("unchecked")
                ArrayList<MessageObject> messages = (ArrayList<MessageObject>) args[1];
                boolean scheduled = Boolean.TRUE.equals(args[2]);
                int mode = (Integer) args[3];
                if (scheduled || mode != 0 || messages == null) {
                    return;
                }
                if (MeowSettings.autoReact(account, dialogId).isEmpty()) {
                    return;
                }
                for (MessageObject message : messages) {
                    maybeReact(account, dialogId, message);
                }
            } catch (Exception ignored) {
            }
        }, NotificationCenter.didReceiveNewMessages);
        // A manual reaction while a job is still queued cancels that job:
        // the user already reacted, auto-react must not pile on or replace
        // it. (Our own confirmed sends also post this, but by then the job
        // has already left the queue, so nothing matches.)
        NotificationCenter.getInstance(account).addObserver((id, acc, args) -> {
            try {
                if (id != NotificationCenter.didUpdateReactions || args == null || args.length < 3) {
                    return;
                }
                long dialogId = (Long) args[0];
                int msgId = (Integer) args[1];
                TLRPC.MessageReactions reactions = (TLRPC.MessageReactions) args[2];
                if (reactions == null || reactions.results == null) {
                    return;
                }
                boolean chosen = false;
                for (TLRPC.ReactionCount rc : reactions.results) {
                    if (rc != null && rc.chosen) {
                        chosen = true;
                        break;
                    }
                }
                if (!chosen) {
                    return;
                }
                synchronized (queue) {
                    Iterator<Job> it = queue.iterator();
                    while (it.hasNext()) {
                        Job job = it.next();
                        if (job.account == account && job.dialogId == dialogId
                                && job.msgId == msgId) {
                            it.remove();
                            // Manual reaction wins; mark handled so a later
                            // copy of the message does not re-queue it.
                            finish(job, true);
                            break;
                        }
                    }
                }
            } catch (Exception ignored) {
            }
        }, NotificationCenter.didUpdateReactions);
    }

    private static void maybeReact(int account, long dialogId, MessageObject message) {
        try {
            if (message == null || message.messageOwner == null || message.getId() <= 0) {
                return;
            }
            if (message.isOut() || message.messageOwner.out) {
                return;
            }
            if (message.messageOwner instanceof TLRPC.TL_messageService || message.messageOwner.action != null) {
                return;
            }
            // A7: same gates as the official reaction path.
            if (DialogObject.isEncryptedDialog(dialogId)) {
                return; // secret chat: reactions are not a thing there
            }
            if (dialogId == UserConfig.getInstance(account).getClientUserId()) {
                return; // Saved Messages: everything is outgoing anyway
            }
            if (!message.isReactionsAvailable()) {
                return; // sponsored / ephemeral / secret media / not sent yet
            }
            if (MeowSettings.isGhostDialog(account, dialogId)) {
                return; // a reaction would blow the ghost cover (privacy P18)
            }
            // A8: server time, not device clock; reject far-future dates too.
            long now = ConnectionsManager.getInstance(account).getCurrentTime();
            if (message.messageOwner.date <= 0 || now - message.messageOwner.date > 600
                    || message.messageOwner.date - now > 120) {
                return; // history load, not a fresh message
            }
            if (alreadyReacted(message)) {
                return;
            }
            Job job = new Job(account, dialogId, message);
            synchronized (queue) {
                if (handled.containsKey(job.key()) || pending.contains(job.key())) {
                    return;
                }
                if (queue.size() >= MAX_QUEUE) {
                    return; // burst protection: drop instead of piling up
                }
                if (job.groupedId != 0) {
                    String albumKey = job.albumKey();
                    if (handledAlbums.containsKey(albumKey) || pendingAlbums.contains(albumKey)) {
                        return; // one reaction per album (A2)
                    }
                    pendingAlbums.add(albumKey);
                }
                pending.add(job.key());
                queue.addLast(job);
            }
            schedulePump();
        } catch (Exception ignored) {
        }
    }

    private static boolean alreadyReacted(MessageObject message) {
        if (message == null || message.messageOwner == null
                || message.messageOwner.reactions == null
                || message.messageOwner.reactions.results == null) {
            return false;
        }
        for (TLRPC.ReactionCount rc : message.messageOwner.reactions.results) {
            if (rc != null && rc.chosen) {
                return true;
            }
        }
        return false;
    }

    private static void markBounded(LinkedHashMap<String, Boolean> map, String key) {
        map.put(key, Boolean.TRUE);
        while (map.size() > HANDLED_CAP) {
            Iterator<String> it = map.keySet().iterator();
            if (!it.hasNext()) {
                break;
            }
            it.next();
            it.remove();
        }
    }

    private static void schedulePump() {
        synchronized (queue) {
            if (pumpScheduled || queue.isEmpty()) {
                return;
            }
            pumpScheduled = true;
        }
        AndroidUtilities.runOnUIThread(MeowAutoReact::pump, 50);
    }

    private static void pump() {
        Job job;
        long waitMs;
        synchronized (queue) {
            pumpScheduled = false;
            if (queue.isEmpty()) {
                return;
            }
            long now = System.currentTimeMillis();
            while (!sentTimes.isEmpty() && now - sentTimes.peekFirst() > 60_000) {
                sentTimes.pollFirst();
            }
            long nextAllowed = Math.max(lastSendAt + SPACING_MS, floodUntil);
            if (sentTimes.size() >= MAX_PER_MINUTE) {
                nextAllowed = Math.max(nextAllowed, sentTimes.peekFirst() + 60_000);
            }
            job = queue.peekFirst();
            waitMs = Math.max(nextAllowed, job.earliestAt) - now;
            if (waitMs > 0) {
                pumpScheduled = true;
                AndroidUtilities.runOnUIThread(MeowAutoReact::pump, waitMs);
                return;
            }
            queue.pollFirst();
            lastSendAt = now;
            sentTimes.addLast(now);
        }
        send(job);
        schedulePump();
    }

    /**
     * Picks an emoji from the CURRENT config (A1), filtered to what this chat
     * allows and to premium only for premium users (A3). Null = do not send.
     */
    private static String pickEmoji(int account, long dialogId, String config) {
        ArrayList<String> pool = new ArrayList<>();
        boolean premium = UserConfig.getInstance(account).isPremium();
        List<TLRPC.TL_availableReaction> list =
                MediaDataController.getInstance(account).getReactionsList();
        HashSet<String> premiumSet = new HashSet<>();
        HashSet<String> knownSet = new HashSet<>();
        if (list != null) {
            for (TLRPC.TL_availableReaction r : list) {
                if (r != null && r.reaction != null && !r.reaction.isEmpty()) {
                    knownSet.add(r.reaction);
                    if (r.premium) {
                        premiumSet.add(r.reaction);
                    }
                }
            }
        }
        if ("all".equals(config)) {
            if (list != null) {
                for (TLRPC.TL_availableReaction r : list) {
                    if (r != null && !r.inactive && r.reaction != null && !r.reaction.isEmpty()
                            && (!r.premium || premium)) {
                        pool.add(r.reaction);
                    }
                }
            }
        } else {
            for (String part : config.split(",")) {
                String e = part.trim();
                if (!e.isEmpty() && (premium || !premiumSet.contains(e))) {
                    pool.add(e);
                }
            }
        }
        // A3/A7: chat-level restrictions, when known.
        if (dialogId < 0 && !DialogObject.isEncryptedDialog(dialogId)) {
            TLRPC.Chat chat = MessagesController.getInstance(account).getChat(-dialogId);
            if (chat != null && !ChatObject.isChannelAndNotMegaGroup(chat)
                    && !ChatObject.canUserDoAction(chat, ChatObject.ACTION_SEND_REACTIONS)) {
                return null; // reactions banned for me in this chat
            }
            TLRPC.ChatFull chatInfo = MessagesController.getInstance(account).getChatFull(-dialogId);
            if (chatInfo != null && chatInfo.available_reactions != null) {
                if (chatInfo.available_reactions instanceof TLRPC.TL_chatReactionsNone) {
                    return null;
                }
                if (chatInfo.available_reactions instanceof TLRPC.TL_chatReactionsSome) {
                    pool.removeIf(e -> !ChatObject.reactionIsAvailable(chatInfo, e));
                }
            }
        }
        if (pool.isEmpty()) {
            return null;
        }
        return pool.get(random.nextInt(pool.size()));
    }

    private static void finish(Job job, boolean success) {
        synchronized (queue) {
            pending.remove(job.key());
            if (job.groupedId != 0) {
                pendingAlbums.remove(job.albumKey());
                if (success) {
                    markBounded(handledAlbums, job.albumKey());
                }
            }
            if (success) {
                markBounded(handled, job.key()); // A4: only after success
            }
        }
    }

    private static void send(Job job) {
        try {
            // A1: re-read everything right before sending. If the user turned
            // it off, switched to open-only and left, or reacted manually
            // while this job waited, do not send (and never overwrite).
            String config = MeowSettings.autoReact(job.account, job.dialogId);
            if (config.isEmpty()) {
                finish(job, false);
                return;
            }
            if (!MeowSettings.autoReactBackground(job.account, job.dialogId)
                    && !isChatOpen(job.account, job.dialogId, job.message)) {
                finish(job, false);
                return;
            }
            if (alreadyReacted(job.message)) {
                finish(job, true); // manual reaction wins; do not retry
                return;
            }
            if (MeowSettings.isGhostDialog(job.account, job.dialogId)) {
                finish(job, false);
                return;
            }
            String emoji = pickEmoji(job.account, job.dialogId, config);
            if (emoji == null || emoji.isEmpty()) {
                finish(job, false);
                return;
            }
            TLRPC.TL_messages_sendReaction req = new TLRPC.TL_messages_sendReaction();
            req.peer = MessagesController.getInstance(job.account).getInputPeer(job.dialogId);
            if (req.peer == null) {
                finish(job, false);
                return;
            }
            req.msg_id = job.msgId;
            TLRPC.TL_reactionEmoji reaction = new TLRPC.TL_reactionEmoji();
            reaction.emoticon = emoji;
            req.reaction.add(reaction);
            req.flags |= 1;
            ConnectionsManager.getInstance(job.account).sendRequest(req, (response, error) -> {
                try {
                    if (response instanceof TLRPC.Updates) {
                        MessagesController.getInstance(job.account)
                                .processUpdates((TLRPC.Updates) response, false);
                        finish(job, true);
                        return;
                    }
                    // A2: FLOOD_WAIT_x -> pause the whole queue, retry later.
                    if (error != null && error.text != null
                            && error.text.startsWith("FLOOD_WAIT")) {
                        long waitSec = 60;
                        try {
                            waitSec = Long.parseLong(
                                    error.text.substring("FLOOD_WAIT_".length()));
                        } catch (Exception ignored) {
                        }
                        waitSec = Math.max(5, Math.min(waitSec, 3600));
                        synchronized (queue) {
                            floodUntil = System.currentTimeMillis() + waitSec * 1000L;
                            if (job.floodRetries < 2) {
                                job.floodRetries++;
                                job.earliestAt = floodUntil;
                                queue.addFirst(job);
                            } else {
                                pending.remove(job.key());
                                if (job.groupedId != 0) {
                                    pendingAlbums.remove(job.albumKey());
                                }
                            }
                        }
                        schedulePump();
                        return;
                    }
                    finish(job, false); // not allowed here etc: silent, no retry loop
                } catch (Exception ignored) {
                    finish(job, false);
                }
            });
        } catch (Exception ignored) {
            finish(job, false);
        }
    }
}
