package org.telegram.ui;

import android.content.ComponentName;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.content.pm.PackageManager;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MeowSettings;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;

import java.util.ArrayList;

/**
 * MeowGram settings screen (Hebrew). Plain programmatic layout on purpose:
 * a ScrollView of switch / action rows bound to {@link MeowSettings}.
 */
public class MeowSettingsActivity extends BaseFragment {

    private static final int MODE_GHOST = 1;
    private static final int MODE_TYPING_HIDDEN = 2;
    private static final int MODE_LOCKED = 3;
    private static final int MODE_ALIAS = 4;

    private static final String[] VOICE_EFFECT_NAMES = {"כבוי", "גבוה", "נמוך", "רובוט"};

    private static final String[] ICON_CLASSES = {
            "org.telegram.messenger.DefaultIcon",
            "org.telegram.messenger.VintageIcon",
            "org.telegram.messenger.AquaIcon",
            "org.telegram.messenger.PremiumIcon",
            "org.telegram.messenger.TurboIcon",
            "org.telegram.messenger.NoxIcon"
    };
    private static final String[] ICON_NAMES = {
            "ברירת מחדל", "וינטג׳", "אקווה", "פרימיום", "טורבו", "נוקס"
    };

    private static final int REQUEST_SAVE_FOLDER = 7711;

    private LinearLayout contentLayout;

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setTitle("הגדרות MeowGram");
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                }
            }
        });

        FrameLayout frameLayout = new FrameLayout(context);
        frameLayout.setBackgroundColor(getThemedColor(Theme.key_windowBackgroundWhite));

        ScrollView scrollView = new ScrollView(context);
        scrollView.setFillViewport(true);
        frameLayout.addView(scrollView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        contentLayout = new LinearLayout(context);
        contentLayout.setOrientation(LinearLayout.VERTICAL);
        contentLayout.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        contentLayout.setPadding(0, AndroidUtilities.dp(8), 0, AndroidUtilities.dp(24));
        scrollView.addView(contentLayout, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        buildContent(context);
        fragmentView = frameLayout;
        return fragmentView;
    }

    @Override
    public void onResume() {
        super.onResume();
        if (contentLayout != null) {
            buildContent(contentLayout.getContext());
        }
    }

    private void buildContent(Context context) {
        contentLayout.removeAllViews();

        addHeader(context, "פרטיות");
        addToggle(context, "הסתרת ״מחובר״",
                "אחרים לא יראו שאתה מחובר, אבל אתה עדיין תראה אותם",
                MeowSettings.KEY_HIDE_ONLINE);
        addAction(context, "צ׳אטים רפאים",
                pickerSubtitle(MODE_GHOST),
                () -> showDialogPicker("צ׳אטים רפאים", MODE_GHOST));
        addNote(context, "שים לב: כשאתה מסתיר את עצמך מאחרים, טלגרם עלולה להסתיר גם ממך את מצב החיבור של אחרים בגלל הדדיות.");
        addAction(context, "הסתרת ״מקליד…״",
                pickerSubtitle(MODE_TYPING_HIDDEN),
                () -> showDialogPicker("הסתרת ״מקליד…״", MODE_TYPING_HIDDEN));
        addToggle(context, "עיכוב אקראי לאישורי קריאה",
                "אישור הקריאה יישלח אחרי עיכוב אקראי קצר",
                MeowSettings.KEY_RANDOM_READ_DELAY);
        addToggle(context, "סימון ״נקרא״ ידני",
                "אישור קריאה לא יישלח עד שתלחץ ״סמן כנקרא״ בתפריט הצ׳אט (צ׳אט רפאים עדיין חוסם לגמרי)",
                MeowSettings.KEY_MANUAL_READ);
        addToggle(context, "צפייה בסטורי בלי להירשם כצופה",
                "האפליקציה לא תדווח לשרת שצפית בסטורי (השרת עדיין עלול לרשום צפייה מהורדת המדיה)",
                MeowSettings.KEY_STORY_GHOST);
        addToggle(context, "תגובה לסטורי בלי סימון צפייה",
                "גם בתגובה לסטורי לא יישלח סימון צפייה (בפועל גם צפייה רגילה לא תסומן)",
                MeowSettings.KEY_STORY_REPLY_GHOST);
        addToggle(context, "הסרת מיקום ופרטי מכשיר מתמונות",
                "מתמונות שנשלחות כקובץ יוסרו נתוני מיקום, מכשיר וזמן לפני השליחה",
                MeowSettings.KEY_STRIP_EXIF);
        addToggle(context, "שם קובץ אקראי לפני שליחה",
                "קבצים ומדיה יוצאים יקבלו שם אקראי, בלי לשנות סיומת",
                MeowSettings.KEY_RANDOM_FILE_NAME);
        addToggle(context, "מיקום משוער במקום מדויק",
                "מיקום שתשלח יוסט באקראי בתוך הרדיוס שבחרת",
                MeowSettings.KEY_FAKE_LOCATION);
        addAction(context, "רדיוס הסטת מיקום",
                MeowSettings.fakeLocationRadius() + " מטר",
                this::showFakeLocationRadiusPicker);
        addToggle(context, "קריאת ערוץ בלי סימון צפיות",
                "לא יישלח סימון צפייה/קריאה לערוצים (השרת עדיין עלול לספור מהורדת התוכן)",
                MeowSettings.KEY_CHANNEL_NO_VIEWS);
        addToggle(context, "״נראה לאחרונה״ לפי לוח זמנים",
                "בשעות שתבחר תיראה לא מחובר",
                MeowSettings.KEY_FAKE_LAST_SEEN);
        addAction(context, "שעות אי־חיבור",
                fakeHoursSubtitle(),
                this::showFakeHoursDialog);
        addToggle(context, "צילום מסך בצ׳אטים סודיים",
                "אפשר לצלם מסך בצ׳אטים סודיים ובמדיה חד־פעמית (עוקף גם חסימת צילום של קוד הנעילה)",
                MeowSettings.KEY_SCREENSHOT_SECRET);
        addToggle(context, "שמירת חד־פעמיות לגלריה",
                "בפתיחת תמונה/סרטון/קול חד־פעמיים הם יישמרו אוטומטית לגלריה בתיקייה MeowGram",
                MeowSettings.KEY_SAVE_VIEW_ONCE);
        addToggle(context, "התעלם מחד־פעמי",
                "מדיה חד־פעמית תתנהג כמו מדיה רגילה: אפשר להיכנס אליה שוב ושוב, בלי טיימר ובלי היעלמות אחרי צפייה",
                MeowSettings.KEY_IGNORE_VIEW_ONCE);
        addToggle(context, "שמירת מדיה מצ׳אטים וערוצים מוגבלים",
                "כפתור שמירה לגלריה (תיקייה MeowGram) והעתקת תוכן כטקסט גם בצ׳אטים וערוצים מוגבלים",
                MeowSettings.KEY_RESTRICTED_SAVE);
        addAction(context, "תיקיית שמירה",
                MeowSettings.saveFolderUri().isEmpty() ? "ברירת מחדל: גלריה / MeowGram" : "תיקייה שבחרת (לחץ להחלפה)",
                this::pickSaveFolder);
        if (!MeowSettings.saveFolderUri().isEmpty()) {
            addAction(context, "איפוס תיקיית שמירה", "חזרה לגלריה בתיקייה MeowGram", () -> {
                MeowSettings.setSaveFolderUri("");
                buildContent(context);
            });
        }
        addToggle(context, "התעלם מהשמדה עצמית בסודיים",
                "הודעות בצ׳אט סודי לא יימחקו כשהטיימר נגמר, הן יישארו אצלך",
                MeowSettings.KEY_IGNORE_SELF_DESTRUCT);
        addToggle(context, "הורדת מדיה מהירה",
                "יותר חיבורי הורדה במקביל, כמו בפרימיום (השרת עדיין יכול להגביל)",
                MeowSettings.KEY_FAST_DOWNLOAD);
        addNote(context, "צ׳אט סודי: הוא שייך למכשיר שבו נפתח ולא מסתנכרן מהאפליקציה הרשמית. בלי התראות פוש לאפליקציה הזו, הזמנה לצ׳אט סודי תגיע רק כשהחיבור ברקע חי — לכן הוא מופעל כברירת מחדל בגרסה הזו, וכדאי לאפשר לאפליקציה פעילות ברקע בהגדרות הטלפון.");
        addToggle(context, "הורדת מדיה אוטומטית למטמון",
                "מדיה מצ׳אטים תורד מראש למטמון, כדי שלא תיעלם אם תימחק",
                MeowSettings.KEY_AUTO_CACHE_MEDIA);

        addToggle(context, "קישור הזמנה חד־פעמי לקבוצה",
                "בפרופיל קבוצה או ערוץ שאתה מנהל יופיע כפתור ליצירת קישור לשימוש אחד",
                MeowSettings.KEY_ONE_TIME_INVITE);
        addToggle(context, "איך אחרים רואים אותי",
                "מציג מי רואה מספר, תמונה, נראה לאחרונה ושם משתמש לפי הגדרות הפרטיות שלך",
                MeowSettings.KEY_HOW_OTHERS_SEE_ME);
        if (MeowSettings.howOthersSeeMe()) {
            addAction(context, "הצג איך אחרים רואים אותי", "לפי הגדרות הפרטיות הנוכחיות", this::showHowOthersSeeMe);
        }
        addToggle(context, "מצב מפתח",
                "מציג מזהה של אנשים, קבוצות וערוצים בפרופיל שלהם, לחיצה מעתיקה",
                MeowSettings.KEY_DEV_MODE);

        addHeader(context, "צ׳אטים");
        addToggle(context, "הסתרת מספר הודעות שלא נקראו",
                "ברשימת הצ׳אטים יופיע סימן קטן במקום המספר, כדי שלא ילחיץ",
                MeowSettings.KEY_HIDE_UNREAD_COUNT);
        addToggle(context, "שליחת קישורים בלי תצוגה מקדימה",
                "קישורים שתשלח יופיעו כקישור נקי, בלי תמונה וכותרת של האתר",
                MeowSettings.KEY_NO_LINK_PREVIEW);
        addToggle(context, "המסך נשאר דולק בצ׳אט",
                "כשאתה בתוך צ׳אט המסך לא יכבה מעצמו (צורך יותר סוללה)",
                MeowSettings.KEY_KEEP_SCREEN_ON);
        addToggle(context, "הסתרת נקודת ״מחובר״ ברשימה",
                "הנקודה הירוקה ליד תמונות ברשימת הצ׳אטים לא תופיע",
                MeowSettings.KEY_HIDE_ONLINE_DOT);
        addToggle(context, "הסתרת מונה צפיות בערוצים",
                "ליד הודעות בערוצים לא יופיע כמה אנשים צפו בהן",
                MeowSettings.KEY_HIDE_VIEWS_COUNT);
        addToggle(context, "בלי תגובה בלחיצה כפולה",
                "לחיצה כפולה על הודעה לא תשים תגובה בטעות",
                MeowSettings.KEY_NO_DOUBLE_TAP_REACTION);
        addToggle(context, "הסתרת ״מקליד…״ ברשימת הצ׳אטים",
                "ברשימה לא יופיע מי מקליד עכשיו, תישאר ההודעה האחרונה",
                MeowSettings.KEY_HIDE_TYPING_IN_LIST);
        addToggle(context, "הסתרת סימני הווי ליד ההודעות שלי",
                "לא יופיעו ווי אחד או שניים ליד הודעות ששלחת (שעון שליחה ושגיאה עדיין יופיעו)",
                MeowSettings.KEY_HIDE_READ_TICKS);
        addToggle(context, "בלי הפעלה אוטומטית של GIF וסרטונים",
                "GIF וסרטונים בצ׳אט לא יתנגנו לבד, רק בלחיצה שלך",
                MeowSettings.KEY_NO_AUTOPLAY_MEDIA);
        addToggle(context, "הסתרת שורת הסטורי ברשימת הצ׳אטים",
                "שורת הסטורי למעלה לא תופיע ברשימת הצ׳אטים (אפשר עדיין לצפות בסטורי מהפרופיל)",
                MeowSettings.KEY_HIDE_STORIES_ROW);
        addToggle(context, "הסתרת ״הועבר מ־״ מעל הודעות",
                "מעל הודעה שהועברה לא יופיע ממי היא הועברה, רק תוכן ההודעה",
                MeowSettings.KEY_HIDE_FORWARDED_LABEL);
        addToggle(context, "הסתרת שם השולח מעל הודעות",
                "בקבוצות ובערוצים לא יופיע שם השולח מעל כל הודעה, למסך נקי יותר",
                MeowSettings.KEY_HIDE_SENDER_NAME);
        addToggle(context, "כינויים מקומיים",
                "שמות חלופיים לצ׳אטים, רק במכשיר הזה",
                MeowSettings.KEY_ALIASES);
        addAction(context, "בחירת כינוי לצ׳אט",
                pickerSubtitle(MODE_ALIAS),
                () -> showDialogPicker("בחירת כינוי לצ׳אט", MODE_ALIAS));
        addToggle(context, "נעילת צ׳אט בטביעת אצבע",
                "צ׳אטים נבחרים יידרשו טביעת אצבע בפתיחה",
                MeowSettings.KEY_CHAT_LOCK);
        addAction(context, "בחירת צ׳אטים לנעילה",
                pickerSubtitle(MODE_LOCKED),
                () -> showDialogPicker("בחירת צ׳אטים לנעילה", MODE_LOCKED));
        addToggle(context, "חיפוש בלי היסטוריה",
                "חיפושים לא יישמרו בהיסטוריית החיפוש",
                MeowSettings.KEY_INCOGNITO_SEARCH);

        addHeader(context, "אבטחה וכלים");
        addToggle(context, "קוד חירום",
                "קוד סודי לפעולת חירום מהירה",
                MeowSettings.KEY_EMERGENCY);
        addAction(context, "הגדרת קוד חירום",
                MeowSettings.hasEmergencyCode() ? "מוגדר קוד חירום" : "לא מוגדר קוד",
                this::showEmergencyCodeDialog);
        addAction(context, "אפקט קול",
                VOICE_EFFECT_NAMES[MeowSettings.voiceEffect()],
                this::showVoiceEffectPicker);
        addAction(context, "משנה קול לשיחות",
                VOICE_EFFECT_NAMES[MeowSettings.callVoiceEffect()] + " · חל מהשיחה הבאה",
                this::showCallVoiceEffectPicker);
        addAction(context, "אייקון האפליקציה",
                iconName(MeowSettings.iconChoice()),
                this::showIconPicker);
    }

    private void pickSaveFolder() {
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            startActivityForResult(intent, REQUEST_SAVE_FOLDER);
        } catch (Exception e) {
            Toast.makeText(getParentActivity(), "לא ניתן לפתוח בורר תיקיות", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public void onActivityResultFragment(int requestCode, int resultCode, Intent data) {
        super.onActivityResultFragment(requestCode, resultCode, data);
        if (requestCode != REQUEST_SAVE_FOLDER) return;
        if (resultCode == Activity.RESULT_OK && data != null && data.getData() != null) {
            Uri uri = data.getData();
            try {
                int flags = data.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                getParentActivity().getContentResolver().takePersistableUriPermission(uri, flags);
            } catch (Exception ignore) {}
            MeowSettings.setSaveFolderUri(uri.toString());
            Toast.makeText(getParentActivity(), "תיקיית השמירה עודכנה", Toast.LENGTH_LONG).show();
            if (contentLayout != null) buildContent(contentLayout.getContext());
        }
    }

    // ---- row builders ----

    private void addHeader(Context context, String text) {
        TextView header = new TextView(context);
        header.setText(text);
        header.setTextSize(14);
        header.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlueText));
        header.setPadding(AndroidUtilities.dp(20), AndroidUtilities.dp(18),
                AndroidUtilities.dp(20), AndroidUtilities.dp(6));
        contentLayout.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void addNote(Context context, String text) {
        TextView note = new TextView(context);
        note.setText(text);
        note.setTextSize(13);
        note.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteGrayText));
        note.setPadding(AndroidUtilities.dp(20), AndroidUtilities.dp(2),
                AndroidUtilities.dp(20), AndroidUtilities.dp(10));
        contentLayout.addView(note, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private LinearLayout makeRow(Context context, String title, String subtitle) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        row.setPadding(AndroidUtilities.dp(20), AndroidUtilities.dp(10),
                AndroidUtilities.dp(20), AndroidUtilities.dp(10));
        row.setBackgroundColor(getThemedColor(Theme.key_windowBackgroundWhite));

        LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView titleView = new TextView(context);
        titleView.setText(title);
        titleView.setTextSize(16);
        titleView.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
        texts.addView(titleView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView subtitleView = new TextView(context);
            subtitleView.setText(subtitle);
            subtitleView.setTextSize(13);
            subtitleView.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteGrayText));
            texts.addView(subtitleView, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        row.addView(texts, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return row;
    }

    private void addRowWithDivider(LinearLayout row) {
        contentLayout.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        View divider = new View(row.getContext());
        divider.setBackgroundColor(getThemedColor(Theme.key_divider));
        LinearLayout.LayoutParams dividerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1);
        dividerParams.setMarginStart(AndroidUtilities.dp(20));
        contentLayout.addView(divider, dividerParams);
    }

    private void addToggle(Context context, String title, String subtitle, final String key) {
        LinearLayout row = makeRow(context, title, subtitle);
        final Switch switchView = new Switch(context);
        switchView.setChecked(MeowSettings.getBool(key));
        switchView.setOnCheckedChangeListener((buttonView, isChecked) ->
                MeowSettings.setBool(key, isChecked));
        row.addView(switchView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        row.setOnClickListener(v -> switchView.setChecked(!switchView.isChecked()));
        addRowWithDivider(row);
    }

    private void addAction(Context context, String title, String subtitle, final Runnable action) {
        LinearLayout row = makeRow(context, title, subtitle);
        row.setOnClickListener(v -> action.run());
        addRowWithDivider(row);
    }

    // ---- subtitles ----

    private String fakeHoursSubtitle() {
        int from = MeowSettings.fakeFromHour();
        int to = MeowSettings.fakeToHour();
        if (from == to) {
            return "לא הוגדר חלון שעות";
        }
        return "מ־" + twoDigits(from) + ":00 עד " + twoDigits(to) + ":00";
    }

    private static String twoDigits(int value) {
        return value < 10 ? "0" + value : String.valueOf(value);
    }

    private String pickerSubtitle(int mode) {
        ArrayList<Long> ids = recentDialogIds();
        if (ids.isEmpty()) {
            return "לחץ לבחירת צ׳אטים";
        }
        int count = 0;
        for (long id : ids) {
            if (isSelected(mode, id)) {
                count++;
            }
        }
        return count == 0 ? "לא נבחרו צ׳אטים" : "נבחרו " + count + " צ׳אטים";
    }

    private static boolean isSelected(int mode, long dialogId) {
        switch (mode) {
            case MODE_GHOST:
                return MeowSettings.isGhostDialog(dialogId);
            case MODE_TYPING_HIDDEN:
                return MeowSettings.isTypingHiddenDialog(dialogId);
            case MODE_LOCKED:
                return MeowSettings.isLockedDialog(dialogId);
            case MODE_ALIAS:
                return !MeowSettings.alias(dialogId).isEmpty();
            default:
                return false;
        }
    }

    private String iconName(String iconClass) {
        for (int i = 0; i < ICON_CLASSES.length; i++) {
            if (ICON_CLASSES[i].equals(iconClass)) {
                return ICON_NAMES[i];
            }
        }
        return ICON_NAMES[0];
    }

    // ---- recent dialogs ----

    private ArrayList<Long> recentDialogIds() {
        ArrayList<Long> ids = new ArrayList<>();
        ArrayList<TLRPC.Dialog> dialogs =
                MessagesController.getInstance(currentAccount).getAllDialogs();
        if (dialogs == null) {
            return ids;
        }
        for (TLRPC.Dialog dialog : dialogs) {
            if (dialog == null || dialog.id == 0 || dialog.isFolder) {
                continue;
            }
            ids.add(dialog.id);
            if (ids.size() >= 50) {
                break;
            }
        }
        return ids;
    }

    private String dialogName(long dialogId) {
        MessagesController controller = MessagesController.getInstance(currentAccount);
        if (dialogId > 0) {
            TLRPC.User user = controller.getUser(dialogId);
            if (user != null) {
                String name = UserObject.getUserName(user);
                if (name != null && !name.isEmpty()) {
                    return name;
                }
            }
        } else {
            TLRPC.Chat chat = controller.getChat(-dialogId);
            if (chat != null && chat.title != null && !chat.title.isEmpty()) {
                return chat.title;
            }
        }
        return "צ׳אט " + dialogId;
    }

    private void showDialogPicker(final String title, final int mode) {
        Context context = getParentActivity();
        if (context == null) {
            return;
        }
        final ArrayList<Long> ids = recentDialogIds();
        if (ids.isEmpty()) {
            AlertDialog.Builder builder = new AlertDialog.Builder(context);
            builder.setTitle(title);
            builder.setMessage("אין צ׳אטים אחרונים להצגה. פתח את רשימת הצ׳אטים ונסה שוב.");
            builder.setPositiveButton("הבנתי", null);
            showDialog(builder.create());
            return;
        }
        CharSequence[] items = new CharSequence[ids.size()];
        for (int i = 0; i < ids.size(); i++) {
            long id = ids.get(i);
            String label = dialogName(id);
            if (mode == MODE_ALIAS) {
                String alias = MeowSettings.alias(id);
                if (!alias.isEmpty()) {
                    label = label + " — כינוי: " + alias;
                }
            } else if (isSelected(mode, id)) {
                label = "✓ " + label;
            }
            items[i] = label;
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setTitle(title);
        builder.setItems(items, (dialog, which) -> {
            if (which < 0 || which >= ids.size()) {
                return;
            }
            long dialogId = ids.get(which);
            if (mode == MODE_ALIAS) {
                showAliasDialog(dialogId);
            } else {
                boolean newValue = !isSelected(mode, dialogId);
                if (mode == MODE_GHOST) {
                    MeowSettings.setGhostDialog(dialogId, newValue);
                } else if (mode == MODE_TYPING_HIDDEN) {
                    MeowSettings.setTypingHiddenDialog(dialogId, newValue);
                } else if (mode == MODE_LOCKED) {
                    MeowSettings.setLockedDialog(dialogId, newValue);
                }
                buildContent(contentLayout.getContext());
                showDialogPicker(title, mode);
            }
        });
        builder.setNegativeButton("סגור", null);
        showDialog(builder.create());
    }

    private void showAliasDialog(final long dialogId) {
        Context context = getParentActivity();
        if (context == null) {
            return;
        }
        final EditText editText = new EditText(context);
        editText.setHint("כינוי מקומי");
        editText.setSingleLine(true);
        editText.setText(MeowSettings.alias(dialogId));
        editText.setSelection(editText.getText().length());

        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setTitle("כינוי ל" + dialogName(dialogId));
        builder.setMessage("השאר ריק כדי למחוק את הכינוי.");
        builder.setView(editText);
        builder.setPositiveButton("שמור", (dialog, which) -> {
            MeowSettings.setAlias(dialogId, editText.getText().toString());
            buildContent(contentLayout.getContext());
        });
        builder.setNegativeButton("ביטול", null);
        showDialog(builder.create());
    }

    // ---- fake hours ----

    private void showFakeHoursDialog() {
        Context context = getParentActivity();
        if (context == null) {
            return;
        }
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        TextView fromLabel = new TextView(context);
        fromLabel.setText("מהשעה (0–23)");
        layout.addView(fromLabel);
        final EditText fromEdit = new EditText(context);
        fromEdit.setInputType(InputType.TYPE_CLASS_NUMBER);
        fromEdit.setSingleLine(true);
        fromEdit.setText(String.valueOf(MeowSettings.fakeFromHour()));
        layout.addView(fromEdit);

        TextView toLabel = new TextView(context);
        toLabel.setText("עד השעה (0–23)");
        layout.addView(toLabel);
        final EditText toEdit = new EditText(context);
        toEdit.setInputType(InputType.TYPE_CLASS_NUMBER);
        toEdit.setSingleLine(true);
        toEdit.setText(String.valueOf(MeowSettings.fakeToHour()));
        layout.addView(toEdit);

        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setTitle("שעות אי־חיבור");
        builder.setMessage("בחלון הזה תיראה לא מחובר. אפשר לחצות חצות, למשל מ־23 עד 7.");
        builder.setView(layout);
        builder.setPositiveButton("שמור", (dialog, which) -> {
            Integer from = parseHour(fromEdit.getText().toString());
            Integer to = parseHour(toEdit.getText().toString());
            if (from == null || to == null) {
                Toast.makeText(context, "יש להזין שעה בין 0 ל־23", Toast.LENGTH_SHORT).show();
                return;
            }
            MeowSettings.setFakeHours(from, to);
            buildContent(contentLayout.getContext());
        });
        builder.setNegativeButton("ביטול", null);
        showDialog(builder.create());
    }

    private static Integer parseHour(String text) {
        if (text == null) {
            return null;
        }
        try {
            int value = Integer.parseInt(text.trim());
            return value >= 0 && value <= 23 ? value : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // ---- emergency code ----

    private void showEmergencyCodeDialog() {
        Context context = getParentActivity();
        if (context == null) {
            return;
        }
        final EditText editText = new EditText(context);
        editText.setHint("קוד חירום");
        editText.setSingleLine(true);
        editText.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_PASSWORD);

        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setTitle("קוד חירום");
        builder.setMessage(MeowSettings.hasEmergencyCode()
                ? "כבר מוגדר קוד. קוד חדש יחליף אותו; השאר ריק כדי למחוק."
                : "הקוד נשמר מגובב בלבד, לא כטקסט גלוי.");
        builder.setView(editText);
        builder.setPositiveButton("שמור", (dialog, which) -> {
            String code = editText.getText().toString();
            MeowSettings.setEmergencyCode(code);
            Toast.makeText(context,
                    code.isEmpty() ? "קוד החירום נמחק" : "קוד החירום נשמר",
                    Toast.LENGTH_SHORT).show();
            buildContent(contentLayout.getContext());
        });
        builder.setNegativeButton("ביטול", null);
        showDialog(builder.create());
    }

    private void showFakeLocationRadiusPicker() {
        Context context = getParentActivity();
        if (context == null) return;
        final int[] values = {100, 500, 1000, 5000};
        CharSequence[] items = new CharSequence[values.length];
        for (int i = 0; i < values.length; i++) {
            items[i] = (values[i] == MeowSettings.fakeLocationRadius() ? "✓ " : "") + values[i] + " מטר";
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setTitle("רדיוס הסטת מיקום");
        builder.setItems(items, (dialog, which) -> {
            MeowSettings.setFakeLocationRadius(values[which]);
            buildContent(contentLayout.getContext());
        });
        builder.setNegativeButton("ביטול", null);
        showDialog(builder.create());
    }

    private String describePrivacyRules(java.util.ArrayList<TLRPC.PrivacyRule> rules) {
        if (rules == null || rules.isEmpty()) return "כולם";
        StringBuilder sb = new StringBuilder();
        for (TLRPC.PrivacyRule rule : rules) {
            String part = null;
            if (rule instanceof TLRPC.TL_privacyValueAllowAll) part = "כולם";
            else if (rule instanceof TLRPC.TL_privacyValueAllowContacts) part = "אנשי קשר";
            else if (rule instanceof TLRPC.TL_privacyValueAllowCloseFriends) part = "חברים קרובים";
            else if (rule instanceof TLRPC.TL_privacyValueAllowPremium) part = "משתמשי פרימיום";
            else if (rule instanceof TLRPC.TL_privacyValueAllowBots) part = "בוטים";
            else if (rule instanceof TLRPC.TL_privacyValueAllowUsers) part = "משתמשים נבחרים";
            else if (rule instanceof TLRPC.TL_privacyValueAllowChatParticipants) part = "חברי קבוצות נבחרות";
            else if (rule instanceof TLRPC.TL_privacyValueDisallowAll) part = "אף אחד";
            else if (rule instanceof TLRPC.TL_privacyValueDisallowContacts) part = "חוץ מאנשי קשר";
            else if (rule instanceof TLRPC.TL_privacyValueDisallowUsers) part = "חוץ ממשתמשים נבחרים";
            else if (rule instanceof TLRPC.TL_privacyValueDisallowChatParticipants) part = "חוץ מחברי קבוצות נבחרות";
            else if (rule instanceof TLRPC.TL_privacyValueDisallowBots) part = "חוץ מבוטים";
            if (part != null) {
                if (sb.length() > 0) sb.append(", ");
                sb.append(part);
            }
        }
        return sb.length() == 0 ? "כולם" : sb.toString();
    }

    private void showHowOthersSeeMe() {
        Context context = getParentActivity();
        if (context == null) return;
        final String[] labels = {"מספר טלפון", "תמונת פרופיל", "נראה לאחרונה"};
        final TLRPC.InputPrivacyKey[] keys = {
                new TLRPC.TL_inputPrivacyKeyPhoneNumber(),
                new TLRPC.TL_inputPrivacyKeyProfilePhoto(),
                new TLRPC.TL_inputPrivacyKeyStatusTimestamp()
        };
        final String[] results = new String[3];
        final int[] done = {0};
        for (int i = 0; i < keys.length; i++) {
            final int idx = i;
            org.telegram.tgnet.tl.TL_account.getPrivacy req = new org.telegram.tgnet.tl.TL_account.getPrivacy();
            req.key = keys[i];
            getConnectionsManager().sendRequest(req, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
                if (error == null && response instanceof org.telegram.tgnet.tl.TL_account.privacyRules) {
                    results[idx] = describePrivacyRules(((org.telegram.tgnet.tl.TL_account.privacyRules) response).rules);
                } else {
                    results[idx] = "לא ידוע";
                }
                if (++done[0] == keys.length) {
                    TLRPC.User me = getMessagesController().getUser(getUserConfig().getClientUserId());
                    String username = me != null && me.username != null && !me.username.isEmpty()
                            ? "@" + me.username + " (גלוי לכולם)" : "אין שם משתמש";
                    StringBuilder msg = new StringBuilder();
                    for (int a = 0; a < labels.length; a++) {
                        msg.append(labels[a]).append(": ").append(results[a]).append("\n");
                    }
                    msg.append("שם משתמש: ").append(username);
                    AlertDialog.Builder builder = new AlertDialog.Builder(context);
                    builder.setTitle("איך אחרים רואים אותי");
                    builder.setMessage(msg.toString());
                    builder.setPositiveButton("הבנתי", null);
                    showDialog(builder.create());
                }
            }));
        }
    }

    // ---- voice effect ----

    private void showVoiceEffectPicker() {
        Context context = getParentActivity();
        if (context == null) {
            return;
        }
        CharSequence[] items = new CharSequence[VOICE_EFFECT_NAMES.length];
        int current = MeowSettings.voiceEffect();
        for (int i = 0; i < VOICE_EFFECT_NAMES.length; i++) {
            items[i] = i == current ? "✓ " + VOICE_EFFECT_NAMES[i] : VOICE_EFFECT_NAMES[i];
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setTitle("אפקט קול");
        builder.setItems(items, (dialog, which) -> {
            MeowSettings.setVoiceEffect(which);
            buildContent(contentLayout.getContext());
        });
        builder.setNegativeButton("ביטול", null);
        showDialog(builder.create());
    }

    private void showCallVoiceEffectPicker() {
        Context context = getParentActivity();
        if (context == null) {
            return;
        }
        CharSequence[] items = new CharSequence[VOICE_EFFECT_NAMES.length];
        int current = MeowSettings.callVoiceEffect();
        for (int i = 0; i < VOICE_EFFECT_NAMES.length; i++) {
            items[i] = i == current ? "✓ " + VOICE_EFFECT_NAMES[i] : VOICE_EFFECT_NAMES[i];
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setTitle("משנה קול לשיחות");
        builder.setItems(items, (dialog, which) -> {
            MeowSettings.setCallVoiceEffect(which);
            buildContent(contentLayout.getContext());
        });
        builder.setNegativeButton("ביטול", null);
        showDialog(builder.create());
    }

    // ---- launcher icon ----

    private void showIconPicker() {
        Context context = getParentActivity();
        if (context == null) {
            return;
        }
        CharSequence[] items = new CharSequence[ICON_NAMES.length];
        String current = MeowSettings.iconChoice();
        for (int i = 0; i < ICON_NAMES.length; i++) {
            items[i] = ICON_CLASSES[i].equals(current) ? "✓ " + ICON_NAMES[i] : ICON_NAMES[i];
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setTitle("אייקון האפליקציה");
        builder.setItems(items, (dialog, which) -> {
            if (which >= 0 && which < ICON_CLASSES.length) {
                applyIcon(ICON_CLASSES[which]);
            }
        });
        builder.setNegativeButton("ביטול", null);
        showDialog(builder.create());
    }

    private void applyIcon(String chosenClass) {
        Context context = getParentActivity();
        if (context == null) {
            return;
        }
        try {
            PackageManager packageManager = context.getPackageManager();
            String packageName = context.getPackageName();
            for (String iconClass : ICON_CLASSES) {
                ComponentName component = new ComponentName(packageName, iconClass);
                int state = iconClass.equals(chosenClass)
                        ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                        : PackageManager.COMPONENT_ENABLED_STATE_DISABLED;
                packageManager.setComponentEnabledSetting(
                        component, state, PackageManager.DONT_KILL_APP);
            }
            MeowSettings.setIconChoice(chosenClass);
            Toast.makeText(context,
                    "האייקון עודכן. ייתכן שייקח רגע עד שיופיע במסך הבית.",
                    Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(context, "לא הצלחתי לעדכן את האייקון", Toast.LENGTH_SHORT).show();
        }
        buildContent(contentLayout.getContext());
    }
}
