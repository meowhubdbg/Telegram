package org.telegram.ui;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.MeowHistory;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;

/**
 * MeowGram history center (7459): every recorded deletion and every saved
 * previous version of an edited message, across all chats, in one
 * searchable screen. Read-only: tapping a card copies its text. Deleted
 * messages themselves still live in their chat (marked there); this screen
 * lists when and where they were deleted, because only the mark and the
 * time are stored, not a second copy of the text.
 */
public class MeowHistoryActivity extends BaseFragment {

    private static final int FILTER_ALL = 0;
    private static final int FILTER_EDITED = 1;
    private static final int FILTER_DELETED = 2;
    private static final int MAX_RENDERED = 200;

    private LinearLayout listLayout;
    private TextView summaryView;
    private final TextView[] filterButtons = new TextView[3];
    private ArrayList<MeowHistory.Entry> entries = new ArrayList<>();
    private int filter = FILTER_ALL;
    private String query = "";

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setTitle("מרכז היסטוריית MeowGram");
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) finishFragment();
            }
        });

        entries = MeowHistory.allEntries(currentAccount);

        FrameLayout frameLayout = new FrameLayout(context);
        frameLayout.setBackgroundColor(getThemedColor(Theme.key_windowBackgroundWhite));

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        frameLayout.addView(root, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        EditText search = new EditText(context);
        search.setHint("חיפוש לפי שם צ׳אט או תוכן…");
        search.setSingleLine(true);
        search.setTextSize(16);
        search.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
        search.setHintTextColor(getThemedColor(Theme.key_windowBackgroundWhiteGrayText2));
        search.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        search.setPadding(AndroidUtilities.dp(20), AndroidUtilities.dp(14),
                AndroidUtilities.dp(20), AndroidUtilities.dp(10));
        search.setContentDescription("חיפוש בהיסטוריית מחיקות ועריכות");
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {
                query = s == null ? "" : s.toString().trim().toLowerCase(Locale.ROOT);
                renderList();
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        root.addView(search, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout filters = new LinearLayout(context);
        filters.setOrientation(LinearLayout.HORIZONTAL);
        filters.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        filters.setPadding(AndroidUtilities.dp(16), AndroidUtilities.dp(4),
                AndroidUtilities.dp(16), AndroidUtilities.dp(8));
        String[] names = {"הכול", "נערכו", "נמחקו"};
        for (int i = 0; i < names.length; i++) {
            final int value = i;
            TextView button = new TextView(context);
            button.setText(names[i]);
            button.setTextSize(15);
            button.setGravity(Gravity.CENTER);
            button.setPadding(AndroidUtilities.dp(18), AndroidUtilities.dp(8),
                    AndroidUtilities.dp(18), AndroidUtilities.dp(8));
            button.setOnClickListener(v -> {
                filter = value;
                updateFilterButtons();
                renderList();
            });
            filterButtons[i] = button;
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.setMarginEnd(AndroidUtilities.dp(8));
            filters.addView(button, params);
        }
        root.addView(filters, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        updateFilterButtons();

        summaryView = new TextView(context);
        summaryView.setTextSize(13);
        summaryView.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteGrayText2));
        summaryView.setGravity(Gravity.RIGHT);
        summaryView.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        summaryView.setPadding(AndroidUtilities.dp(20), 0,
                AndroidUtilities.dp(20), AndroidUtilities.dp(8));
        root.addView(summaryView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        ScrollView scrollView = new ScrollView(context);
        scrollView.setFillViewport(true);
        listLayout = new LinearLayout(context);
        listLayout.setOrientation(LinearLayout.VERTICAL);
        listLayout.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        listLayout.setPadding(0, 0, 0, AndroidUtilities.dp(24));
        scrollView.addView(listLayout, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scrollView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        renderList();
        fragmentView = frameLayout;
        return fragmentView;
    }

    private void updateFilterButtons() {
        for (int i = 0; i < filterButtons.length; i++) {
            TextView button = filterButtons[i];
            if (button == null) continue;
            boolean selected = filter == i;
            button.setTypeface(selected ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            button.setTextColor(getThemedColor(selected
                    ? Theme.key_windowBackgroundWhiteBlueHeader
                    : Theme.key_windowBackgroundWhiteGrayText2));
        }
    }

    private String dialogName(long dialogId) {
        try {
            MessagesController controller = MessagesController.getInstance(currentAccount);
            if (dialogId > 0) {
                TLRPC.User user = controller.getUser(dialogId);
                if (user != null) {
                    String name = UserObject.getUserName(user);
                    if (name != null && !name.isEmpty()) return name;
                }
            } else if (DialogObject.isEncryptedDialog(dialogId)) {
                return "צ׳אט סודי";
            } else {
                TLRPC.Chat chat = controller.getChat(-dialogId);
                if (chat != null && chat.title != null && !chat.title.isEmpty()) {
                    return chat.title;
                }
            }
        } catch (Throwable ignored) {
        }
        return "צ׳אט " + dialogId;
    }

    private void renderList() {
        if (listLayout == null) return;
        Context context = listLayout.getContext();
        listLayout.removeAllViews();

        int deletedCount = 0;
        int editedCount = 0;
        for (MeowHistory.Entry entry : entries) {
            if (entry.deleted) deletedCount++;
            if (!entry.versions.isEmpty()) editedCount++;
        }
        summaryView.setText("נשמרו במכשיר: " + deletedCount + " מחיקות · "
                + editedCount + " הודעות עם גרסאות קודמות. לחיצה על כרטיס מעתיקה את הטקסט.");

        SimpleDateFormat dateFormat = new SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault());
        int rendered = 0;
        int matched = 0;
        for (MeowHistory.Entry entry : entries) {
            boolean hasVersions = !entry.versions.isEmpty();
            if (filter == FILTER_EDITED && !hasVersions) continue;
            if (filter == FILTER_DELETED && !entry.deleted) continue;
            String name = dialogName(entry.dialogId);
            StringBuilder body = new StringBuilder();
            if (hasVersions) {
                for (int i = 0; i < entry.versions.size(); i++) {
                    if (i > 0) body.append("\n\n");
                    body.append("גרסה קודמת ").append(i + 1).append(":\n")
                            .append(entry.versions.get(i));
                }
            }
            if (!query.isEmpty()
                    && !name.toLowerCase(Locale.ROOT).contains(query)
                    && !body.toString().toLowerCase(Locale.ROOT).contains(query)) {
                continue;
            }
            matched++;
            if (rendered >= MAX_RENDERED) continue;
            rendered++;

            LinearLayout card = new LinearLayout(context);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            card.setPadding(AndroidUtilities.dp(20), AndroidUtilities.dp(12),
                    AndroidUtilities.dp(20), AndroidUtilities.dp(12));

            StringBuilder title = new StringBuilder(name);
            if (entry.deleted && hasVersions) title.append(" · נמחקה ונערכה");
            else if (entry.deleted) title.append(" · הודעה שנמחקה");
            else title.append(" · הודעה שנערכה");
            TextView titleView = new TextView(context);
            titleView.setText(title.toString());
            titleView.setTextSize(16);
            titleView.setTypeface(Typeface.DEFAULT_BOLD);
            titleView.setGravity(Gravity.RIGHT);
            titleView.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
            card.addView(titleView, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            StringBuilder detail = new StringBuilder();
            if (entry.deleted && entry.deletedAt > 0) {
                detail.append("נמחקה ב־").append(dateFormat.format(new Date(entry.deletedAt)));
            }
            if (hasVersions) {
                if (detail.length() > 0) detail.append("\n");
                detail.append(body);
            } else if (entry.deleted) {
                if (detail.length() > 0) detail.append("\n");
                detail.append("ההודעה עצמה עדיין בצ׳אט, מסומנת כמחוקה.");
            }
            TextView detailView = new TextView(context);
            detailView.setText(detail.toString());
            detailView.setTextSize(14);
            detailView.setGravity(Gravity.RIGHT);
            detailView.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteGrayText2));
            detailView.setPadding(0, AndroidUtilities.dp(4), 0, 0);
            card.addView(detailView, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            final String copyText = body.toString();
            card.setOnClickListener(v -> {
                if (copyText.trim().isEmpty()) {
                    Toast.makeText(context, "אין טקסט שמור להעתקה, ההודעה עצמה בצ׳אט",
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                try {
                    ClipboardManager clipboard = (ClipboardManager)
                            context.getSystemService(Context.CLIPBOARD_SERVICE);
                    if (clipboard != null) {
                        clipboard.setPrimaryClip(ClipData.newPlainText("MeowGram", copyText));
                    }
                    Toast.makeText(context, "הטקסט הועתק", Toast.LENGTH_SHORT).show();
                } catch (Throwable ignored) {
                }
            });
            listLayout.addView(card, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            View divider = new View(context);
            divider.setBackgroundColor(getThemedColor(Theme.key_divider));
            listLayout.addView(divider, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, AndroidUtilities.dp(1))));
        }

        if (matched == 0) {
            TextView empty = new TextView(context);
            empty.setText(entries.isEmpty()
                    ? "עדיין לא נשמרו מחיקות או עריכות במכשיר הזה.\nכשמישהו ימחק או יערוך הודעה, היא תופיע כאן."
                    : "לא נמצא כלום בחיפוש הזה.");
            empty.setTextSize(15);
            empty.setGravity(Gravity.CENTER);
            empty.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteGrayText2));
            empty.setPadding(AndroidUtilities.dp(24), AndroidUtilities.dp(48),
                    AndroidUtilities.dp(24), AndroidUtilities.dp(24));
            listLayout.addView(empty, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        } else if (matched > rendered) {
            TextView more = new TextView(context);
            more.setText("מוצגות " + rendered + " מתוך " + matched + ". חפש כדי לצמצם.");
            more.setTextSize(13);
            more.setGravity(Gravity.CENTER);
            more.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteGrayText2));
            more.setPadding(AndroidUtilities.dp(24), AndroidUtilities.dp(16),
                    AndroidUtilities.dp(24), AndroidUtilities.dp(16));
            listLayout.addView(more, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
    }
}
