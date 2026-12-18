package org.telegram.messenger;

import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;

/**
 * MeowGram: automatic reaction on every new incoming message in chats where
 * the user enabled it (per-dialog config in MeowSettings.autoReact).
 * Silent on any failure: chats that disallow reactions or a specific emoji
 * simply get no reaction.
 */
public class MeowAutoReact {

    private static final boolean[] initialized = new boolean[UserConfig.MAX_ACCOUNT_COUNT];
    private static final HashSet<String> handled = new HashSet<>();
    private static final Random random = new Random();

    private MeowAutoReact() {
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
                String config = MeowSettings.autoReact(dialogId);
                if (config.isEmpty()) {
                    return;
                }
                if (!MeowSettings.autoReactBackground(dialogId)
                        && NotificationsController.getInstance(account).getOpenedDialogId() != dialogId) {
                    return; // user chose: only while this chat is open
                }
                for (MessageObject message : messages) {
                    maybeReact(account, dialogId, message, config);
                }
            } catch (Exception ignored) {
            }
        }, NotificationCenter.didReceiveNewMessages);
    }

    private static void maybeReact(int account, long dialogId, MessageObject message, String config) {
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
            long now = System.currentTimeMillis() / 1000L;
            if (message.messageOwner.date <= 0 || now - message.messageOwner.date > 600) {
                return; // history load, not a fresh message
            }
            if (message.messageOwner.reactions != null && message.messageOwner.reactions.results != null) {
                for (TLRPC.ReactionCount rc : message.messageOwner.reactions.results) {
                    if (rc != null && rc.chosen) {
                        return; // already reacted myself
                    }
                }
            }
            String key = account + ":" + dialogId + ":" + message.getId();
            synchronized (handled) {
                if (!handled.add(key)) {
                    return;
                }
                if (handled.size() > 2000) {
                    handled.clear();
                    handled.add(key);
                }
            }
            String emoji = pickEmoji(account, config);
            if (emoji == null || emoji.isEmpty()) {
                return;
            }
            final int msgId = message.getId();
            long delay = 1500 + random.nextInt(4500);
            AndroidUtilities.runOnUIThread(() -> send(account, dialogId, msgId, emoji), delay);
        } catch (Exception ignored) {
        }
    }

    private static String pickEmoji(int account, String config) {
        if ("all".equals(config)) {
            List<TLRPC.TL_availableReaction> list = MediaDataController.getInstance(account).getReactionsList();
            ArrayList<String> pool = new ArrayList<>();
            boolean premium = UserConfig.getInstance(account).isPremium();
            if (list != null) {
                for (TLRPC.TL_availableReaction r : list) {
                    if (r != null && !r.inactive && r.reaction != null && !r.reaction.isEmpty()
                            && (!r.premium || premium)) {
                        pool.add(r.reaction);
                    }
                }
            }
            if (pool.isEmpty()) {
                return null;
            }
            return pool.get(random.nextInt(pool.size()));
        }
        String[] parts = config.split(",");
        ArrayList<String> pool = new ArrayList<>();
        for (String part : parts) {
            String e = part.trim();
            if (!e.isEmpty()) {
                pool.add(e);
            }
        }
        if (pool.isEmpty()) {
            return null;
        }
        return pool.get(random.nextInt(pool.size()));
    }

    private static void send(int account, long dialogId, int msgId, String emoji) {
        try {
            TLRPC.TL_messages_sendReaction req = new TLRPC.TL_messages_sendReaction();
            req.peer = MessagesController.getInstance(account).getInputPeer(dialogId);
            if (req.peer == null) {
                return;
            }
            req.msg_id = msgId;
            TLRPC.TL_reactionEmoji reaction = new TLRPC.TL_reactionEmoji();
            reaction.emoticon = emoji;
            req.reaction.add(reaction);
            req.flags |= 1;
            ConnectionsManager.getInstance(account).sendRequest(req, (response, error) -> {
                if (response instanceof TLRPC.Updates) {
                    MessagesController.getInstance(account).processUpdates((TLRPC.Updates) response, false);
                }
                // errors are ignored on purpose: reaction not allowed here
            });
        } catch (Exception ignored) {
        }
    }
}
