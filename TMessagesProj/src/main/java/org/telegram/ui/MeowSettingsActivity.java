package org.telegram.ui;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Build;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.biometric.BiometricManager;
import androidx.biometric.BiometricPrompt;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.fragment.app.FragmentActivity;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MeowHistory;
import org.telegram.messenger.MeowSettings;
import org.telegram.messenger.MeowUpdateChecker;
import org.telegram.messenger.browser.Browser;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.Switch;

import java.util.ArrayList;
import java.util.Locale;

/**
 * MeowGram settings screen (Hebrew). Plain programmatic layout on purpose:
 * a ScrollView of switch / action rows bound to {@link MeowSettings}.
 *
 * The whole screen sits behind a biometric / device-credential gate when
 * the device has a lock, so someone holding an unlocked phone cannot turn
 * off chat lock, see which chats are ghost/locked, or replace the
 * emergency code without authenticating.
 */
public class MeowSettingsActivity extends BaseFragment {

    private static final int MODE_GHOST = 1;
    private static final int MODE_TYPING_HIDDEN = 2;
    private static final int MODE_LOCKED = 3;
    private static final int MODE_ALIAS = 4;

    private static final String[] VOICE_EFFECT_NAMES = {"כבוי", "גבוה", "נמוך", "רובוט"};
    private static final String[] UPDATE_FREQ_NAMES = {"בכל פתיחת אפליקציה", "פעם ביום", "פעם בשבוע"};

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
    // 7712 is MeowMediaSaver.REQUEST_SAVE_AS; do not reuse it here.
    private static final int REQUEST_AUTH = 7713;
    private static final long RELOCK_AFTER_MS = 60_000;
    private static final int PICKER_MAX_RENDERED = 200;

    private ScrollView scrollView;
    private LinearLayout contentLayout;
    private View lastDivider;

    private boolean authenticated;
    private boolean authPromptShowing;
    private String searchQuery = "";
    private boolean buildingContent;
    private long pausedAt;
    private long authenticatedAt;
    private boolean howOthersLoading;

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

        scrollView = new ScrollView(context);
        scrollView.setFillViewport(true);
        frameLayout.addView(scrollView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        contentLayout = new LinearLayout(context);
        contentLayout.setOrientation(LinearLayout.VERTICAL);
        contentLayout.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        contentLayout.setPadding(0, AndroidUtilities.dp(8), 0, AndroidUtilities.dp(24));
        scrollView.addView(contentLayout, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        fragmentView = frameLayout;
        if (getParentActivity() == null || canAuthenticate()) {
            // Never build the content ungated just because the activity is
            // not attached yet; onResume retries the gate.
            showLockedPlaceholder(context);
            requestAuthentication();
        } else {
            authenticated = true;
            authenticatedAt = System.currentTimeMillis();
            buildContent(context);
        }
        return fragmentView;
    }

    @Override
    public void onResume() {
        super.onResume();
        if (contentLayout == null) return;
        long now = System.currentTimeMillis();
        if (authenticated && canAuthenticate() && pausedAt > 0
                && now - pausedAt > RELOCK_AFTER_MS
                && now - authenticatedAt > RELOCK_AFTER_MS) {
            authenticated = false;
            showLockedPlaceholder(contentLayout.getContext());
            requestAuthentication();
            return;
        }
        if (authenticated) {
            buildContent(contentLayout.getContext());
        } else if (!authPromptShowing) {
            if (canAuthenticate()) {
                requestAuthentication();
            } else if (getParentActivity() != null) {
                onAuthenticated(); // no device lock: warning note is shown
            }
        }
    }

    @Override
    public void onPause() {
        super.onPause();
        pausedAt = System.currentTimeMillis();
    }

    // ---- biometric gate ----

    private boolean canAuthenticate() {
        Activity activity = getParentActivity();
        if (activity == null) return false;
        try {
            int authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG
                    | BiometricManager.Authenticators.DEVICE_CREDENTIAL;
            if (BiometricManager.from(activity).canAuthenticate(authenticators)
                    == BiometricManager.BIOMETRIC_SUCCESS) {
                return true;
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
        try {
            KeyguardManager keyguard = (KeyguardManager) activity.getSystemService(Context.KEYGUARD_SERVICE);
            return keyguard != null && keyguard.isDeviceSecure();
        } catch (Exception e) {
            return false;
        }
    }

    private void showLockedPlaceholder(Context context) {
        contentLayout.removeAllViews();
        lastDivider = null;
        TextView text = new TextView(context);
        text.setText("הגדרות MeowGram נעולות\nנדרש אימות כדי להיכנס");
        text.setTextSize(17);
        text.setGravity(Gravity.CENTER);
        text.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
        text.setPadding(AndroidUtilities.dp(24), AndroidUtilities.dp(64),
                AndroidUtilities.dp(24), AndroidUtilities.dp(24));
        text.setContentDescription("הגדרות MeowGram נעולות. נדרש אימות כדי להיכנס.");
        contentLayout.addView(text, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void onAuthenticated() {
        authenticated = true;
        authPromptShowing = false;
        authenticatedAt = System.currentTimeMillis();
        pausedAt = 0;
        if (contentLayout != null) buildContent(contentLayout.getContext());
    }

    private void onAuthenticationFailed() {
        authPromptShowing = false;
        Activity activity = getParentActivity();
        if (activity != null) {
            Toast.makeText(activity, "האימות נכשל, ההגדרות לא נפתחו", Toast.LENGTH_LONG).show();
        }
        finishFragment();
    }

    private void requestAuthentication() {
        if (authPromptShowing || authenticated) return;
        Activity activity = getParentActivity();
        if (activity == null) return;
        try {
            if (activity instanceof FragmentActivity) {
                int authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG
                        | BiometricManager.Authenticators.DEVICE_CREDENTIAL;
                if (BiometricManager.from(activity).canAuthenticate(authenticators)
                        == BiometricManager.BIOMETRIC_SUCCESS) {
                    authPromptShowing = true;
                    BiometricPrompt prompt = new BiometricPrompt((FragmentActivity) activity,
                            ContextCompat.getMainExecutor(activity),
                            new BiometricPrompt.AuthenticationCallback() {
                                @Override
                                public void onAuthenticationError(int errorCode, @NonNull CharSequence errString) {
                                    // user cancel / lockout / failure: stay locked and leave
                                    onAuthenticationFailed();
                                }

                                @Override
                                public void onAuthenticationSucceeded(@NonNull BiometricPrompt.AuthenticationResult result) {
                                    onAuthenticated();
                                }
                            });
                    prompt.authenticate(new BiometricPrompt.PromptInfo.Builder()
                            .setTitle("הגדרות MeowGram")
                            .setSubtitle("אמת כדי לפתוח את ההגדרות")
                            .setAllowedAuthenticators(authenticators)
                            .build());
                    return;
                }
            }
        } catch (Exception e) {
            FileLog.e(e);
            authPromptShowing = false;
        }
        try {
            KeyguardManager keyguard = (KeyguardManager) activity.getSystemService(Context.KEYGUARD_SERVICE);
            if (keyguard != null && keyguard.isDeviceSecure()) {
                Intent intent = keyguard.createConfirmDeviceCredentialIntent(
                        "הגדרות MeowGram", "אמת כדי לפתוח את ההגדרות");
                if (intent != null) {
                    authPromptShowing = true;
                    activity.startActivityForResult(intent, REQUEST_AUTH);
                    return;
                }
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
        // No device lock to verify against: do not trap the user out of the
        // settings; buildContent shows a warning note instead.
        onAuthenticated();
    }

    // ---- content ----

    private void buildContent(Context context) {
        if (contentLayout == null || !authenticated) return;
        buildingContent = true;
        try {
            buildContentInternal(context);
        } finally {
            buildingContent = false;
        }
        applySearchFilter();
    }

    private void buildContentInternal(Context context) {
        final int scrollY = scrollView != null ? scrollView.getScrollY() : 0;
        contentLayout.removeAllViews();
        lastDivider = null;

        addSearchBox(context);
        addQuickModes(context);

        if (!canAuthenticate()) {
            addNote(context, "שים לב: אין נעילת מכשיר (טביעת אצבע/קוד), ולכן אי אפשר להגן על המסך הזה באימות. מי שמחזיק את הטלפון פתוח יכול לשנות כאן הכול.");
        }

        addHeader(context, "פרטיות ורפאים");
        addToggle(context, "שמירת הודעות שנמחקו ונערכו",
                "דלוק כברירת מחדל. הודעות שהצד השני מחק יישארו אצלך מסומנות, וגרסאות קודמות של הודעות שנערכו יישמרו. כיבוי עוצר שמירה חדשה ומסתיר את הסימונים, אבל לא מוחק את מה שכבר נשמר",
                MeowSettings.KEY_ANTI_DELETE, false, MeowSettings.antiDelete());
        addAction(context, "מרכז היסטוריית מחיקות ועריכות",
                "כל ההודעות שנמחקו וכל הגרסאות הקודמות של הודעות שנערכו, מכל הצ׳אטים, במסך אחד עם חיפוש. לחיצה מעתיקה את הטקסט",
                true, () -> presentFragment(new MeowHistoryActivity()));
        addAction(context, "ניקוי היסטוריית מחיקות ועריכות",
                "מוחק מהמכשיר את כל סימוני המחיקה והגרסאות הקודמות שנשמרו לחשבון הנוכחי. אי אפשר לשחזר",
                true, this::confirmClearHistory);
        addToggle(context, "הסתרת ״מחובר״",
                "לא יישלח לשרת שאתה מחובר. שים לב: פעילות אחרת (פתיחת צ׳אט, שליחה, הורדת מדיה) עדיין עלולה לחשוף לשרת מתי היית פעיל",
                MeowSettings.KEY_HIDE_ONLINE);
        addNote(context, "הדדיות: כשאתה מסתיר את עצמך מאחרים, טלגרם עלולה להסתיר גם ממך את מצב החיבור וה״נראה לאחרונה״ של אחרים.");
        addAction(context, "צ׳אטים רפאים",
                pickerSubtitle(MODE_GHOST) + " · בלי אישורי קריאה ובלי ״מקליד״ בצ׳אטים האלה",
                true, () -> showDialogPicker("צ׳אטים רפאים", MODE_GHOST));
        addAction(context, "הסתרת ״מקליד…״",
                pickerSubtitle(MODE_TYPING_HIDDEN),
                true, () -> showDialogPicker("הסתרת ״מקליד…״", MODE_TYPING_HIDDEN));
        addToggle(context, "עיכוב אקראי לאישורי קריאה",
                "אישור הקריאה יישלח אחרי עיכוב אקראי קצר. לא חל על צ׳אט רפאים או כש״נקרא ידני״ דלוק — שם לא נשלח אישור בכלל עד שתסמן בעצמך",
                MeowSettings.KEY_RANDOM_READ_DELAY);
        addToggle(context, "סימון ״נקרא״ ידני",
                "אישור קריאה לא יישלח עד שתלחץ ״סמן כנקרא״ בתפריט הצ׳אט (צ׳אט רפאים עדיין חוסם לגמרי, גם אחרי לחיצה)",
                MeowSettings.KEY_MANUAL_READ);
        addToggle(context, "צפייה בסטורי בלי להירשם כצופה",
                "האפליקציה לא תדווח לשרת שצפית בסטורי (השרת עדיין עלול לרשום צפייה מהורדת המדיה)",
                MeowSettings.KEY_STORY_GHOST);
        addToggle(context, "תגובה לסטורי בלי סימון צפייה",
                "כל אחד משני מתגי הסטורי לבדו חוסם את סימון הצפייה. אבל התגובה עצמה היא הודעה — מי שיקבל אותה יבין שצפית",
                MeowSettings.KEY_STORY_REPLY_GHOST);
        addToggle(context, "קריאת ערוץ בלי סימון צפיות",
                "לא יישלח סימון צפייה/קריאה לערוצים (השרת עדיין עלול לספור מהורדת התוכן)",
                MeowSettings.KEY_CHANNEL_NO_VIEWS);
        addToggle(context, "״נראה לאחרונה״ לפי לוח זמנים",
                "בשעות שתבחר תיראה לא מחובר, גם אם ״הסתרת מחובר״ כבוי. מחוץ לחלון תחזור להיראות כרגיל",
                MeowSettings.KEY_FAKE_LAST_SEEN, true);
        addAction(context, "שעות אי־חיבור",
                fakeHoursSubtitle(),
                MeowSettings.fakeLastSeen(), this::showFakeHoursDialog);
        addToggle(context, "חיפוש בלי היסטוריה",
                "חיפושים לא יישמרו בהיסטוריית החיפוש במכשיר הזה. חיפוש גלובלי עדיין נשלח לשרת טלגרם כמו תמיד",
                MeowSettings.KEY_INCOGNITO_SEARCH);

        addHeader(context, "מדיה וקבצים");
        addToggle(context, "צילום מסך בצ׳אטים סודיים ובמדיה חד־פעמית",
                "אפשר לצלם מסך רק בצ׳אטים סודיים ובמדיה חד־פעמית. בצ׳אטים וערוצים מוגבלים ובמדיה בתשלום הגנת הצילום נשארת כמו שהיא. לא מבטל את הגנת הצילום של קוד הנעילה של האפליקציה. שים לב: בצ׳אט סודי הצד השני עדיין עלול לקבל התראה שצילמת",
                MeowSettings.KEY_SCREENSHOT_SECRET);
        addToggle(context, "שמירת חד־פעמיות לגלריה",
                "בפתיחת תמונה/סרטון/קול חד־פעמיים הם יישמרו אוטומטית לגלריה בתיקייה MeowGram, או לתיקיית השמירה שבחרת למטה אם בחרת אחת. אם גם ״התעלם מחד־פעמי״ דלוק, המדיה גם תישאר בצ׳אט וגם תישמר",
                MeowSettings.KEY_SAVE_VIEW_ONCE);
        addToggle(context, "התעלם מחד־פעמי",
                "מדיה חד־פעמית תתנהג כמו מדיה רגילה: אפשר להיכנס אליה שוב ושוב, בלי טיימר ובלי היעלמות אחרי צפייה, והשולח לא יקבל סימון שצפית. לא חל על מדיה בתשלום",
                MeowSettings.KEY_IGNORE_VIEW_ONCE);
        addToggle(context, "שמירת מדיה מצ׳אטים וערוצים מוגבלים",
                "כפתור שמירה לגלריה (תיקייה MeowGram, או תיקיית השמירה שבחרת) והעתקת תוכן כטקסט גם בצ׳אטים וערוצים שמגבילים העברה. לא עוקף מדיה חד־פעמית, מדיה בתשלום או הגנת צילום מסך — לאלה יש מתגים נפרדים",
                MeowSettings.KEY_RESTRICTED_SAVE);
        addToggle(context, "התעלם מהשמדה עצמית בסודיים",
                "הודעות בצ׳אט סודי לא יימחקו כשהטיימר נגמר, הן יישארו אצלך",
                MeowSettings.KEY_IGNORE_SELF_DESTRUCT);
        addNote(context, "צ׳אט סודי שייך למכשיר שבו נפתח ולא מסתנכרן מהאפליקציה הרשמית. בלי התראות פוש לאפליקציה הזו, הזמנה לצ׳אט סודי תגיע רק כשהחיבור ברקע חי — כדאי לאפשר לאפליקציה פעילות ברקע בהגדרות הטלפון.");
        addToggle(context, "הסרת מיקום ופרטי מכשיר מתמונות",
                "מתמונות שנשלחות כקובץ יוסרו נתוני מיקום, מכשיר וזמן לפני השליחה. אם ההסרה נכשלת, התמונה לא תישלח בכלל, כדי לא לחשוף אותם בטעות",
                MeowSettings.KEY_STRIP_EXIF);
        addToggle(context, "שם קובץ אקראי לפני שליחה",
                "קבצים שנשלחים כמסמך יקבלו שם אקראי, בלי לשנות סיומת. העברת הודעה קיימת שומרת את השם המקורי מהשרת",
                MeowSettings.KEY_RANDOM_FILE_NAME);
        addToggle(context, "מיקום משוער במקום מדויק",
                "מיקום שתשלח יוסט באקראי בתוך הרדיוס שבחרת",
                MeowSettings.KEY_FAKE_LOCATION, true);
        addAction(context, "רדיוס הסטת מיקום",
                MeowSettings.fakeLocationRadius() + " מטר",
                MeowSettings.fakeLocation(), this::showFakeLocationRadiusPicker);
        String folderName = MeowSettings.saveFolderDisplayName();
        addAction(context, "תיקיית שמירה",
                folderName.isEmpty() ? "ברירת מחדל: גלריה / MeowGram" : "התיקייה שבחרת: " + folderName,
                true, this::pickSaveFolder);
        addAction(context, "איפוס תיקיית שמירה", "חזרה לגלריה בתיקייה MeowGram",
                !MeowSettings.saveFolderUri().isEmpty(), () -> {
                    MeowSettings.setSaveFolderUri("");
                    buildContent(context);
                });
        addToggle(context, "הורדת מדיה אוטומטית למטמון",
                "מדיה מצ׳אטים תורד מראש למטמון, כדי שלא תיעלם אם תימחק",
                MeowSettings.KEY_AUTO_CACHE_MEDIA);
        addToggle(context, "הורדת מדיה מהירה",
                "יותר חיבורי הורדה במקביל, כמו בפרימיום (השרת עדיין יכול להגביל)",
                MeowSettings.KEY_FAST_DOWNLOAD);

        addHeader(context, "צ׳אטים ותצוגה");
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
        addToggle(context, "העברה בלי ״הועבר מ־״",
                "כשמעבירים הודעה היא תישלח בלי כותרת ״הועבר מ־״ ובלי שם המקור, כאילו שלחת אותה בעצמך. המדיה, הכיתוב והעיצוב נשמרים. שים לב: בהודעות עם תוכן מוגבל ההעברה חסומה על ידי טלגרם בכל מקרה, ובווידג׳טים השרת עלול להשאיר את המקור",
                MeowSettings.KEY_FORWARD_NO_AUTHOR);
        addToggle(context, "הסתרת שם השולח מעל הודעות",
                "בקבוצות ובערוצים לא יופיע שם השולח מעל כל הודעה, למסך נקי יותר",
                MeowSettings.KEY_HIDE_SENDER_NAME);
        addToggle(context, "הסתרת תצוגה מקדימה ברשימת הצ׳אטים",
                "ברשימת הצ׳אטים לא יופיע תוכן ההודעה האחרונה, רק ״הודעה מוסתרת״. טוב כשמישהו מציץ מעבר לכתף",
                MeowSettings.KEY_HIDE_MESSAGE_PREVIEW);
        addToggle(context, "הסתרת תמונות פרופיל ברשימת הצ׳אטים",
                "במקום תמונת פרופיל יופיעו אותיות ראשונות על רקע צבעוני, כמו בצ׳אט בלי תמונה",
                MeowSettings.KEY_HIDE_AVATARS_IN_LIST);
        addToggle(context, "עיצוב זכוכית",
                "הסרגל העליון, שורת ההודעה, התפריטים ורשימת הצ׳אטים הופכים לזכוכית שקופה עם טשטוש וגבול בהיר, כמו באייפון. השינוי נראה מיד. עלול לצרוך קצת יותר סוללה",
                MeowSettings.KEY_GLASS_DESIGN);
        if (MeowSettings.consumeGlassDisabledNotice()) {
            Toast.makeText(context,
                "עיצוב הזכוכית כובה בהפעלה הזו כי האפליקציה קרסה בהפעלה הקודמת. אפשר להדליק אותו שוב כאן",
                Toast.LENGTH_LONG).show();
        }
        addToggle(context, "הסתרת כוכב פרימיום ברשימה",
                "כוכב הפרימיום ליד שמות ברשימת הצ׳אטים לא יופיע (סטטוס אימוג׳י אישי עדיין יופיע)",
                MeowSettings.KEY_HIDE_PREMIUM_STAR);
        addToggle(context, "הסתרת שעת ההודעה האחרונה ברשימה",
                "ברשימת הצ׳אטים לא תופיע השעה או התאריך של ההודעה האחרונה (סימן נעוץ עדיין יופיע)",
                MeowSettings.KEY_HIDE_TIME_IN_LIST);
        addToggle(context, "הסתרת סימן השתקה ברשימה",
                "סימן הפעמון עם הקו ליד צ׳אטים מושתקים לא יופיע ברשימת הצ׳אטים",
                MeowSettings.KEY_HIDE_MUTE_ICON_IN_LIST);
        addToggle(context, "הסתרת סימן אימות ברשימה",
                "הווי הכחול ליד שמות מאומתים לא יופיע ברשימת הצ׳אטים (אזהרות הונאה עדיין יופיעו)",
                MeowSettings.KEY_HIDE_VERIFIED_IN_LIST);
        addToggle(context, "הסתרת ריאקשנים מתחת להודעות",
                "מתחת להודעות בצ׳אט לא יופיעו הריאקשנים של אחרים, למסך נקי יותר. עדיין אפשר לשים ריאקשן בלחיצה ארוכה על הודעה",
                MeowSettings.KEY_HIDE_REACTIONS_IN_CHAT);
        addToggle(context, "הסתרת כפתור תגובות בערוצים",
                "מתחת לפוסטים בערוצים לא יופיע כפתור התגובות. כל עוד זה דלוק אי אפשר לפתוח תגובות מהפוסט עצמו",
                MeowSettings.KEY_HIDE_COMMENTS_BUTTON);
        addToggle(context, "הסתרת תג אזכור (@) ברשימה",
                "ברשימת הצ׳אטים לא יופיע תג ה־@ כשמישהו מזכיר אותך. מספר ההודעות שלא נקראו עדיין יופיע כרגיל",
                MeowSettings.KEY_HIDE_MENTION_BADGE_IN_LIST);
        addToggle(context, "הסתרת סרגל הודעה נעוצה בצ׳אט",
                "הסרגל של ההודעה הנעוצה בראש הצ׳אט לא יופיע, למסך נקי יותר. ההודעה עצמה נשארת נעוצה, פשוט לא רואים את הסרגל. אם הצ׳אט פתוח, סגור ופתח אותו מחדש",
                MeowSettings.KEY_HIDE_PINNED_BAR);
        addToggle(context, "הסתרת סימן נעוץ ברשימה",
                "סימן הנעוץ ליד השעה ברשימת הצ׳אטים לא יופיע. הצ׳אט עצמו נשאר נעוץ למעלה כרגיל",
                MeowSettings.KEY_HIDE_PIN_ICON_IN_LIST);
        addToggle(context, "הסתרת שעת ההודעה בצ׳אט",
                "בתוך הצ׳אט לא תופיע השעה ליד כל הודעה, למסך נקי יותר. הודעות מתוזמנות עדיין יציגו את שעת השליחה שלהן, וסימן העיפרון של הודעה ערוכה נשאר",
                MeowSettings.KEY_HIDE_TIME_IN_CHAT);
        addToggle(context, "הסתרת טיוטה ברשימת הצ׳אטים",
                "ברשימת הצ׳אטים לא יופיע טקסט הטיוטה שהתחלת לכתוב ולא שלחת, ובמקומו תופיע ההודעה האחרונה כרגיל. הטיוטה עצמה נשארת בתוך הצ׳אט ולא נמחקת",
                MeowSettings.KEY_HIDE_DRAFT_IN_LIST);
        addToggle(context, "הסתרת סטטוס אימוג׳י ברשימה",
                "ברשימת הצ׳אטים לא יופיע האימוג׳י האישי ליד השם. אם לאיש יש פרימיום, כוכב הפרימיום עדיין יופיע במקומו, וסימן אימות כחול של ערוץ עדיין יופיע",
                MeowSettings.KEY_HIDE_EMOJI_STATUS_IN_LIST);
        addToggle(context, "הסתרת שורת הסטטוס בצ׳אט",
                "מתחת לשם בראש הצ׳אט לא יופיעו ״מחובר״, ״נראה לאחרונה״, מספר חברים או ״מקליד…״, למסך נקי יותר. סגור ופתח את הצ׳אט אחרי הדלקה או כיבוי",
                MeowSettings.KEY_HIDE_CHAT_HEADER_STATUS);
        addToggle(context, "הסתרת כיתוב ״נערכה״",
                "ליד הודעה שנערכה לא יופיע הכיתוב ״נערכה״ של טלגרם. סימן העיפרון של היסטוריית העריכות נשאר כרגיל כשהוא דלוק",
                MeowSettings.KEY_HIDE_EDITED_LABEL);
        addToggle(context, "הסתרת כיתוב ״דרך בוט״",
                "ליד שם השולח לא יופיע הכיתוב ״דרך @בוט״ בהודעות שנשלחו דרך בוט, למסך נקי יותר. ההודעה עצמה נשארת כרגיל",
                MeowSettings.KEY_HIDE_VIA_BOT_LABEL);
        addToggle(context, "הסתרת תג ריאקשנים ברשימה",
                "ברשימת הצ׳אטים לא יופיע תג הלב כשמישהו שם ריאקשן על הודעה שלך. מספר ההודעות שלא נקראו עדיין יופיע כרגיל",
                MeowSettings.KEY_HIDE_REACTION_BADGE_IN_LIST);
        addToggle(context, "הסתרת תג מנהל בקבוצות",
                "ליד שם השולח בקבוצות לא יופיע תג ״מנהל״, ״בעלים״ או תג אישי, למסך נקי יותר. שם השולח עצמו נשאר כרגיל",
                MeowSettings.KEY_HIDE_ADMIN_TAG);
        addToggle(context, "הסתרת חתימת מחבר בערוצים",
                "ליד שעת ההודעה בערוץ לא תופיע חתימת המחבר של הפוסט, למסך נקי יותר. שם הערוץ וההודעה עצמה נשארים כרגיל",
                MeowSettings.KEY_HIDE_POST_AUTHOR);
        addToggle(context, "הסתרת תג הצבעות בסקר ברשימה",
                "ברשימת הצ׳אטים לא יופיע תג ההצבעות כשמישהו מצביע בסקר שלך. מספר ההודעות שלא נקראו עדיין יופיע כרגיל",
                MeowSettings.KEY_HIDE_POLL_VOTES_BADGE_IN_LIST);
        addToggle(context, "הסתרת סימן אימות בוט ברשימה",
                "ברשימת הצ׳אטים לא יופיע סימן האימות הקטן של בוט ליד השם. סימן אימות כחול רגיל ואזהרות הונאה נשארים כרגיל",
                MeowSettings.KEY_HIDE_BOT_VERIFIED_IN_LIST);
        addToggle(context, "הסתרת סימן מנעול של צ׳אט סודי ברשימה",
                "ברשימת הצ׳אטים לא יופיע סימן המנעול ליד שם של צ׳אט סודי, ככה שלא רואים במבט מהיר שזה צ׳אט סודי. הצ׳אט עצמו נשאר סודי כרגיל",
                MeowSettings.KEY_HIDE_SECRET_LOCK_IN_LIST);
        addToggle(context, "הסתרת סימן הועבר ברשימה",
                "ברשימת הצ׳אטים לא יופיע סימן החץ הקטן לפני הודעה שהועברה, למסך נקי יותר. ההודעה עצמה נשארת כרגיל",
                MeowSettings.KEY_HIDE_FORWARD_ICON_IN_LIST);
        addToggle(context, "הסתרת סימן מתנה ברשימה",
                "ברשימת הצ׳אטים לא יופיע סימן המתנה הקטן לפני הודעת מתנה, למסך נקי יותר. ההודעה עצמה נשארת כרגיל",
                MeowSettings.KEY_HIDE_GIFT_ICON_IN_LIST);
        addAction(context, "זמן השהיית ריאקשן אוטומטי",
                "ברירת מחדל לכל הצ׳אטים: " + MeowSettings.autoReactDelaySec() + " שניות. אפשר לדרוס לכל צ׳אט בבורר הריאקשן בתוך הצ׳אט",
                true, this::showAutoReactDelayPicker);
        addToggle(context, "כינויים מקומיים",
                "שמות חלופיים לצ׳אטים, רק במכשיר הזה",
                MeowSettings.KEY_ALIASES, true);
        addAction(context, "בחירת כינוי לצ׳אט",
                pickerSubtitle(MODE_ALIAS),
                MeowSettings.aliasesEnabled(),
                () -> showDialogPicker("בחירת כינוי לצ׳אט", MODE_ALIAS));
        addToggle(context, "נעילת צ׳אט בטביעת אצבע",
                "צ׳אטים נבחרים יידרשו אימות בכל פתיחה — מהרשימה, מהתראה, מחיפוש או מקישור — ותוכן שלהם לא יופיע בתצוגה המקדימה ברשימה ובחיפוש ולא בהתראות. בלי נעילת מכשיר (טביעת אצבע/קוד) אי אפשר לפתוח צ׳אט נעול",
                MeowSettings.KEY_CHAT_LOCK, true);
        addAction(context, "בחירת צ׳אטים לנעילה",
                pickerSubtitle(MODE_LOCKED),
                MeowSettings.chatLockEnabled(),
                () -> showDialogPicker("בחירת צ׳אטים לנעילה", MODE_LOCKED));

        addHeader(context, "אבטחה וכלים");
        addToggle(context, "קוד חירום",
                "כשמקלידים את הקוד בחיפוש הצ׳אטים, רשימת הצ׳אטים מתכסה במסך ״אין צ׳אטים״ עד סגירת האפליקציה לגמרי. זה כיסוי זמני בלבד: שום דבר לא נמחק, והתראות, טאבים והגדרות עדיין נגישים. הקוד נראה על המסך בזמן ההקלדה, וחלקים ממנו עלולים להישלח כחיפוש רגיל לפני ההתאמה המלאה",
                MeowSettings.KEY_EMERGENCY, true);
        addAction(context, "הגדרת קוד חירום",
                emergencySubtitle(),
                MeowSettings.emergencyEnabled(), this::showEmergencyCodeDialog);
        addAction(context, "איך אחרים רואים אותי",
                "מי רואה מספר, תמונה, נראה לאחרונה ושם משתמש לפי הגדרות הפרטיות שלך",
                true, this::showHowOthersSeeMe);
        addToggle(context, "קישור הזמנה חד־פעמי לקבוצה",
                "בפרופיל קבוצה או ערוץ שאתה מנהל יופיע כפתור ליצירת קישור לשימוש אחד",
                MeowSettings.KEY_ONE_TIME_INVITE);
        addToggle(context, "מצב מפתח",
                "מציג מזהה של אנשים, קבוצות וערוצים בפרופיל שלהם, לחיצה מעתיקה",
                MeowSettings.KEY_DEV_MODE);
        addAction(context, "אפקט קול להודעות קוליות",
                VOICE_EFFECT_NAMES[MeowSettings.voiceEffect()] + " · חל על הודעות קוליות שתקליט ותשלח",
                true, this::showVoiceEffectPicker);
        addAction(context, "משנה קול לשיחות",
                VOICE_EFFECT_NAMES[MeowSettings.callVoiceEffect()] + " · הצד השני ישמע את הקול שלך משונה בשיחות. חל מהשיחה הבאה, לא על הודעות קוליות",
                true, this::showCallVoiceEffectPicker);
        addAction(context, "אייקון האפליקציה",
                iconName(MeowSettings.iconChoice()),
                true, this::showIconPicker);
        addAction(context, "תבניות הודעה מהירות",
                snippetsSubtitle() + " · בתוך צ׳אט: תפריט שלוש הנקודות ← תבניות מהירות, והטקסט נכנס לתיבת ההקלדה",
                true, this::showSnippetsManager);
        addAction(context, "גיבוי הגדרות MeowGram",
                "מעתיק את כל ההגדרות כטקסט ללוח, כדי לשמור או להעביר למכשיר אחר. קוד החירום לא נכנס לגיבוי. שים לב: בגיבוי יש גם כינויים ורשימות צ׳אטים, אל תשלח אותו לאנשים אחרים",
                true, this::exportSettingsToClipboard);
        addAction(context, "שחזור הגדרות מהלוח",
                "מדביק גיבוי שהעתקת קודם ומחיל אותו על ההגדרות הנוכחיות, אחרי אישור שלך",
                true, this::importSettingsFromClipboard);

        addHeader(context, "עדכונים וקישורים");
        addToggle(context, "בדיקת עדכונים אוטומטית",
                "האפליקציה תבדוק אם יצאה גרסה חדשה ותודיע בהתראה עם קישור לערוץ. בלי התקנה שקטה",
                MeowSettings.KEY_UPDATE_AUTO_CHECK, true, MeowSettings.updateAutoCheck());
        addAction(context, "תדירות בדיקת עדכונים",
                UPDATE_FREQ_NAMES[MeowSettings.updateFreq()],
                MeowSettings.updateAutoCheck(), this::showUpdateFreqPicker);
        addAction(context, "בדיקת עדכון עכשיו",
                "גרסה נוכחית: קוד " + MeowUpdateChecker.currentVersionCode(),
                true, this::manualUpdateCheck);
        addAction(context, "ערוץ MeowGram בטלגרם",
                "@meowgramOC · גרסאות חדשות והודעות",
                true, () -> openLink(MeowUpdateChecker.CHANNEL_URL));
        addAction(context, "הקוד ב־GitHub",
                "github.com/meowhubdbg/Telegram · קוד פתוח",
                true, () -> openLink(MeowUpdateChecker.GITHUB_URL));

        if (scrollView != null && scrollY > 0) {
            scrollView.post(() -> scrollView.scrollTo(0, scrollY));
        }
    }

    private String emergencySubtitle() {
        if (!MeowSettings.hasEmergencyCode()) return "לא מוגדר קוד";
        if (MeowSettings.hasLegacyEmergencyCode()) {
            return "מוגדר קוד ישן — מומלץ להגדיר מחדש (לפחות " + MeowSettings.EMERGENCY_CODE_MIN_LENGTH + " תווים)";
        }
        return "מוגדר קוד חירום";
    }

    private void confirmClearHistory() {
        Context context = getParentActivity();
        if (context == null) return;
        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setTitle("ניקוי היסטוריית מחיקות ועריכות");
        builder.setMessage("כל סימוני המחיקה והגרסאות הקודמות שנשמרו לחשבון הנוכחי יימחקו מהמכשיר. אי אפשר לשחזר אותם. להמשיך?");
        builder.setPositiveButton("נקה הכול", (dialog, which) -> {
            MeowHistory.clear(currentAccount);
            Toast.makeText(context, "ההיסטוריה נוקתה", Toast.LENGTH_LONG).show();
            if (contentLayout != null) buildContent(contentLayout.getContext());
        });
        builder.setNegativeButton("ביטול", null);
        showDialog(builder.create());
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
        if (requestCode == REQUEST_AUTH) {
            if (resultCode == Activity.RESULT_OK) onAuthenticated();
            else onAuthenticationFailed();
            return;
        }
        super.onActivityResultFragment(requestCode, resultCode, data);
        if (requestCode != REQUEST_SAVE_FOLDER) return;
        if (resultCode == Activity.RESULT_OK && data != null && data.getData() != null) {
            Uri uri = data.getData();
            try {
                int flags = data.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                getParentActivity().getContentResolver().takePersistableUriPermission(uri, flags);
            } catch (Exception ignore) {}
            MeowSettings.setSaveFolderUri(uri.toString());
            String name = MeowSettings.saveFolderDisplayName();
            Toast.makeText(getParentActivity(),
                    name.isEmpty() ? "תיקיית השמירה עודכנה" : "תיקיית השמירה עודכנה: " + name,
                    Toast.LENGTH_LONG).show();
            if (contentLayout != null) buildContent(contentLayout.getContext());
        }
    }

    // ---- settings search + quick modes (7459) ----

    private void addSearchBox(Context context) {
        EditText search = new EditText(context);
        search.setHint("חיפוש בהגדרות MeowGram…");
        search.setSingleLine(true);
        search.setTextSize(16);
        search.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
        search.setHintTextColor(getThemedColor(Theme.key_windowBackgroundWhiteGrayText2));
        search.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        search.setPadding(AndroidUtilities.dp(20), AndroidUtilities.dp(12),
                AndroidUtilities.dp(20), AndroidUtilities.dp(12));
        search.setContentDescription("חיפוש בהגדרות MeowGram");
        if (!searchQuery.isEmpty()) {
            search.setText(searchQuery);
            search.setSelection(searchQuery.length());
        }
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {
                if (buildingContent) return;
                searchQuery = s == null ? "" : s.toString().trim();
                applySearchFilter();
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        search.setTag("always");
        contentLayout.addView(search, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    /** Hides rows that do not match the search; a matching header shows its whole section. */
    private void applySearchFilter() {
        if (contentLayout == null) return;
        String query = searchQuery.trim().toLowerCase(Locale.ROOT);
        int count = contentLayout.getChildCount();
        if (query.isEmpty()) {
            for (int i = 0; i < count; i++) {
                contentLayout.getChildAt(i).setVisibility(View.VISIBLE);
            }
            return;
        }
        int sectionStart = -1;
        boolean sectionHeaderMatches = false;
        boolean sectionHasMatch = false;
        for (int i = 0; i <= count; i++) {
            String tag = i < count && contentLayout.getChildAt(i).getTag() instanceof String
                    ? (String) contentLayout.getChildAt(i).getTag() : null;
            boolean isHeader = tag != null && tag.startsWith("header:");
            if (i == count || isHeader) {
                if (sectionStart >= 0) {
                    boolean showSection = sectionHeaderMatches || sectionHasMatch;
                    contentLayout.getChildAt(sectionStart)
                            .setVisibility(showSection ? View.VISIBLE : View.GONE);
                }
                if (i == count) break;
                sectionStart = i;
                sectionHeaderMatches = tag.substring("header:".length()).contains(query);
                sectionHasMatch = false;
                continue;
            }
            View child = contentLayout.getChildAt(i);
            if ("always".equals(tag) || tag == null) {
                child.setVisibility(View.VISIBLE);
            } else if (tag.startsWith("row:")) {
                boolean matches = sectionHeaderMatches
                        || tag.substring("row:".length()).contains(query);
                child.setVisibility(matches ? View.VISIBLE : View.GONE);
                if (matches && !sectionHeaderMatches) sectionHasMatch = true;
            }
        }
    }

    private static final String[][] QUICK_MODES = {
            {"רפאים מלא", "מסתיר מחובר, סטורי וערוצים, בלי היסטוריית חיפוש",
                    MeowSettings.KEY_HIDE_ONLINE, MeowSettings.KEY_STORY_GHOST,
                    MeowSettings.KEY_STORY_REPLY_GHOST, MeowSettings.KEY_CHANNEL_NO_VIEWS,
                    MeowSettings.KEY_INCOGNITO_SEARCH, MeowSettings.KEY_RANDOM_READ_DELAY},
            {"מסך נקי", "בלי מספרים מלחיצים, סטורי וריאקשנים על המסך",
                    MeowSettings.KEY_HIDE_UNREAD_COUNT, MeowSettings.KEY_HIDE_STORIES_ROW,
                    MeowSettings.KEY_HIDE_TYPING_IN_LIST, MeowSettings.KEY_HIDE_REACTIONS_IN_CHAT,
                    MeowSettings.KEY_HIDE_COMMENTS_BUTTON, MeowSettings.KEY_NO_AUTOPLAY_MEDIA,
                    MeowSettings.KEY_NO_DOUBLE_TAP_REACTION},
            {"שליטה במדיה", "חד־פעמיות נשמרות, מדיה מוגבלת נשמרת, בלי פרטי מיקום",
                    MeowSettings.KEY_SAVE_VIEW_ONCE, MeowSettings.KEY_IGNORE_VIEW_ONCE,
                    MeowSettings.KEY_RESTRICTED_SAVE, MeowSettings.KEY_STRIP_EXIF,
                    MeowSettings.KEY_RANDOM_FILE_NAME},
    };

    private boolean quickModeOn(String[] mode) {
        for (int i = 2; i < mode.length; i++) {
            if (!MeowSettings.getBool(mode[i])) return false;
        }
        return true;
    }

    private void addQuickModes(Context context) {
        addHeader(context, "מצבים מהירים");
        // Quick modes stay visible while searching the settings below them.
        contentLayout.getChildAt(contentLayout.getChildCount() - 1).setTag("always");
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        row.setPadding(AndroidUtilities.dp(16), AndroidUtilities.dp(4),
                AndroidUtilities.dp(16), AndroidUtilities.dp(4));
        row.setTag("always");
        for (String[] mode : QUICK_MODES) {
            boolean on = quickModeOn(mode);
            TextView button = new TextView(context);
            button.setText(mode[0] + "\n" + (on ? "דלוק" : "כבוי"));
            button.setTextSize(15);
            button.setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            button.setGravity(Gravity.CENTER);
            button.setTextColor(getThemedColor(on
                    ? Theme.key_windowBackgroundWhiteBlueHeader
                    : Theme.key_windowBackgroundWhiteBlackText));
            button.setPadding(AndroidUtilities.dp(8), AndroidUtilities.dp(12),
                    AndroidUtilities.dp(8), AndroidUtilities.dp(12));
            button.setBackground(rowBackground());
            button.setContentDescription("מצב " + mode[0] + ", " + mode[1]
                    + (on ? ". דלוק, לחץ לכיבוי" : ". כבוי, לחץ להדלקה"));
            button.setOnClickListener(v -> {
                boolean turnOn = !quickModeOn(mode);
                for (int i = 2; i < mode.length; i++) {
                    MeowSettings.setBool(mode[i], turnOn);
                }
                Toast.makeText(context, "מצב ״" + mode[0] + "״ " + (turnOn ? "הודלק" : "כובה"),
                        Toast.LENGTH_SHORT).show();
                buildContent(context);
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            params.setMarginEnd(AndroidUtilities.dp(8));
            row.addView(button, params);
        }
        contentLayout.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        addNote(context, "לחיצה על מצב מדליקה בבת אחת את כל המתגים שלו, ולחיצה נוספת מכבה אותם. כל מתג עדיין אפשר לשנות לבד למטה.");
    }

    // ---- quick templates manager + settings backup (7459) ----

    private String snippetsSubtitle() {
        int count = MeowSettings.snippets().size();
        return count == 0 ? "אין עדיין תבניות" : "נשמרו " + count + " תבניות";
    }

    private void showSnippetsManager() {
        Context context = getParentActivity();
        if (context == null) return;
        ArrayList<String> snippets = MeowSettings.snippets();
        CharSequence[] items = new CharSequence[snippets.size() + 1];
        for (int i = 0; i < snippets.size(); i++) {
            String text = snippets.get(i).replace('\n', ' ');
            items[i] = text.length() > 80 ? text.substring(0, 80) + "…" : text;
        }
        items[snippets.size()] = "➕ הוסף תבנית חדשה";
        new AlertDialog.Builder(context)
                .setTitle("תבניות הודעה מהירות")
                .setItems(items, (dialog, which) -> {
                    if (which == snippets.size()) {
                        showAddSnippetDialog();
                    } else {
                        showSnippetOptions(which);
                    }
                })
                .setNegativeButton("סגור", null)
                .show();
    }

    private void showSnippetOptions(final int index) {
        Context context = getParentActivity();
        if (context == null) return;
        ArrayList<String> snippets = MeowSettings.snippets();
        if (index < 0 || index >= snippets.size()) return;
        String text = snippets.get(index);
        new AlertDialog.Builder(context)
                .setTitle("תבנית")
                .setMessage(text)
                .setPositiveButton("העתק", (dialog, which) -> {
                    copyToClipboard(context, text);
                    Toast.makeText(context, "התבנית הועתקה", Toast.LENGTH_SHORT).show();
                })
                .setNeutralButton("מחק", (dialog, which) -> {
                    MeowSettings.removeSnippet(index);
                    Toast.makeText(context, "התבנית נמחקה", Toast.LENGTH_SHORT).show();
                    if (contentLayout != null) buildContent(contentLayout.getContext());
                    showSnippetsManager();
                })
                .setNegativeButton("חזרה", (dialog, which) -> showSnippetsManager())
                .show();
    }

    private void showAddSnippetDialog() {
        Context context = getParentActivity();
        if (context == null) return;
        EditText field = makeDialogEditText(context, "טקסט התבנית", "טקסט התבנית החדשה");
        field.setSingleLine(false);
        field.setMinLines(2);
        LinearLayout container = makeDialogContainer(context);
        container.addView(field);
        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle("תבנית חדשה")
                .setView(container)
                .setPositiveButton("שמור", null)
                .setNegativeButton("ביטול", (d, which) -> showSnippetsManager())
                .create();
        dialog.setOnShowListener(d -> {
            View button = dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE);
            if (button == null) return;
            button.setOnClickListener(v -> {
                String text = field.getText() == null ? "" : field.getText().toString();
                if (text.trim().isEmpty()) {
                    Toast.makeText(context, "צריך לכתוב טקסט", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (!MeowSettings.addSnippet(text)) {
                    Toast.makeText(context, "לא נשמר: תבנית כזו כבר קיימת, ארוכה מדי או שהרשימה מלאה",
                            Toast.LENGTH_LONG).show();
                    return;
                }
                dialog.dismiss();
                Toast.makeText(context, "התבנית נשמרה", Toast.LENGTH_SHORT).show();
                if (contentLayout != null) buildContent(contentLayout.getContext());
                showSnippetsManager();
            });
        });
        showDialog(dialog);
    }

    private void copyToClipboard(Context context, String text) {
        try {
            ClipboardManager clipboard = (ClipboardManager)
                    context.getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard != null) {
                clipboard.setPrimaryClip(ClipData.newPlainText("MeowGram", text));
            }
        } catch (Throwable ignored) {
        }
    }

    private void exportSettingsToClipboard() {
        Context context = getParentActivity();
        if (context == null) return;
        String json = MeowSettings.exportSettingsJson();
        if (json.isEmpty()) {
            Toast.makeText(context, "הגיבוי נכשל, נסה שוב", Toast.LENGTH_LONG).show();
            return;
        }
        copyToClipboard(context, json);
        Toast.makeText(context, "הגיבוי הועתק ללוח. שמור אותו במקום בטוח, אל תשלח אותו לאנשים אחרים",
                Toast.LENGTH_LONG).show();
    }

    private void importSettingsFromClipboard() {
        Context context = getParentActivity();
        if (context == null) return;
        String text = "";
        try {
            ClipboardManager clipboard = (ClipboardManager)
                    context.getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard != null && clipboard.hasPrimaryClip()
                    && clipboard.getPrimaryClip() != null
                    && clipboard.getPrimaryClip().getItemCount() > 0) {
                CharSequence clip = clipboard.getPrimaryClip().getItemAt(0).coerceToText(context);
                text = clip == null ? "" : clip.toString();
            }
        } catch (Throwable ignored) {
        }
        int count = MeowSettings.countImportableSettings(text);
        if (count < 0) {
            Toast.makeText(context, "בלוח אין גיבוי הגדרות של MeowGram. קודם העתק גיבוי עם ״גיבוי הגדרות MeowGram״",
                    Toast.LENGTH_LONG).show();
            return;
        }
        final String backup = text;
        new AlertDialog.Builder(context)
                .setTitle("שחזור הגדרות")
                .setMessage("נמצא גיבוי עם " + count + " הגדרות. השחזור יחליף את ההגדרות הנוכחיות באלה שבגיבוי. להמשיך?")
                .setPositiveButton("שחזר", (dialog, which) -> {
                    int applied = MeowSettings.importSettingsJson(backup);
                    if (applied < 0) {
                        Toast.makeText(context, "השחזור נכשל", Toast.LENGTH_LONG).show();
                    } else {
                        Toast.makeText(context, "שוחזרו " + applied + " הגדרות", Toast.LENGTH_LONG).show();
                        if (contentLayout != null) buildContent(contentLayout.getContext());
                    }
                })
                .setNegativeButton("ביטול", null)
                .show();
    }

    // ---- row builders ----

    private Drawable rowBackground() {
        int rippleColor = getThemedColor(Theme.key_listSelector);
        int bgColor = getThemedColor(Theme.key_windowBackgroundWhite);
        return new RippleDrawable(ColorStateList.valueOf(rippleColor),
                new ColorDrawable(bgColor), null);
    }

    private void addHeader(Context context, String text) {
        if (lastDivider != null && lastDivider.getParent() == contentLayout) {
            contentLayout.removeView(lastDivider);
            lastDivider = null;
        }
        TextView header = new TextView(context);
        header.setText(text);
        header.setTextSize(14);
        header.setTypeface(Typeface.DEFAULT_BOLD);
        header.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlueHeader));
        header.setGravity(Gravity.RIGHT);
        header.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        header.setPadding(AndroidUtilities.dp(20), AndroidUtilities.dp(18),
                AndroidUtilities.dp(20), AndroidUtilities.dp(6));
        ViewCompat.setAccessibilityHeading(header, true);
        header.setTag("header:" + text.toLowerCase(Locale.ROOT));
        contentLayout.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void addNote(Context context, String text) {
        TextView note = new TextView(context);
        note.setText(text);
        note.setTextSize(13);
        note.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteGrayText2));
        note.setGravity(Gravity.RIGHT);
        note.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        note.setPadding(AndroidUtilities.dp(20), AndroidUtilities.dp(2),
                AndroidUtilities.dp(20), AndroidUtilities.dp(10));
        note.setTag("row:" + text.toLowerCase(Locale.ROOT));
        contentLayout.addView(note, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private LinearLayout makeRow(Context context, String title, String subtitle) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        // Hebrew UI: physical layout, trailing control (switch/chevron) is
        // inserted first so it sits on the left, text on the right, in both
        // RTL and LTR locales.
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setPadding(AndroidUtilities.dp(20), AndroidUtilities.dp(10),
                AndroidUtilities.dp(20), AndroidUtilities.dp(10));
        row.setBackground(rowBackground());
        row.setMinimumHeight(AndroidUtilities.dp(52));

        LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        TextView titleView = new TextView(context);
        titleView.setGravity(Gravity.RIGHT);
        titleView.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        titleView.setText(title);
        titleView.setTextSize(16);
        titleView.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
        texts.addView(titleView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView subtitleView = new TextView(context);
            subtitleView.setGravity(Gravity.RIGHT);
            subtitleView.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            subtitleView.setText(subtitle);
            subtitleView.setTextSize(13);
            subtitleView.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteGrayText2));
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
        divider.setTag(row.getTag());
        divider.setBackgroundColor(getThemedColor(Theme.key_divider));
        LinearLayout.LayoutParams dividerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, AndroidUtilities.dp(1)));
        dividerParams.setMarginStart(AndroidUtilities.dp(20));
        contentLayout.addView(divider, dividerParams);
        lastDivider = divider;
    }

    private Switch makeSwitch(Context context) {
        Switch switchView = new Switch(context, getResourceProvider());
        switchView.setColors(Theme.key_switchTrack, Theme.key_switchTrackChecked,
                Theme.key_windowBackgroundWhite, Theme.key_windowBackgroundWhite);
        return switchView;
    }

    private void addToggle(Context context, String title, String subtitle, final String key) {
        addToggle(context, title, subtitle, key, false);
    }

    private void addToggle(Context context, String title, String subtitle,
                           final String key, boolean rebuildOnChange) {
        addToggle(context, title, subtitle, key, rebuildOnChange, MeowSettings.getBool(key));
    }

    private void addToggle(Context context, String title, String subtitle,
                           final String key, boolean rebuildOnChange, boolean initialChecked) {
        LinearLayout row = makeRow(context, title, subtitle);
        row.setTag("row:" + (title + " " + (subtitle == null ? "" : subtitle)).toLowerCase(Locale.ROOT));
        final Switch switchView = makeSwitch(context);
        switchView.setChecked(initialChecked, false);
        switchView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        switchView.setFocusable(false);
        row.setFocusable(true);
        row.setContentDescription(title + (switchView.isChecked() ? ", מופעל" : ", כבוי")
                + (subtitle != null && !subtitle.isEmpty() ? ". " + subtitle : ""));
        switchView.setOnCheckedChangeListener((view, isChecked) -> {
            MeowSettings.setBool(key, isChecked);
            row.setContentDescription(title + (isChecked ? ", מופעל" : ", כבוי")
                    + (subtitle != null && !subtitle.isEmpty() ? ". " + subtitle : ""));
            if (rebuildOnChange) {
                row.postDelayed(() -> {
                    if (contentLayout != null) buildContent(contentLayout.getContext());
                }, 220);
            }
        });
        LinearLayout.LayoutParams switchParams = new LinearLayout.LayoutParams(
                AndroidUtilities.dp(44), AndroidUtilities.dp(28));
        switchParams.setMarginEnd(AndroidUtilities.dp(12));
        row.addView(switchView, 0, switchParams);
        row.setOnClickListener(v -> switchView.setChecked(!switchView.isChecked(), true));
        addRowWithDivider(row);
    }

    private void addAction(Context context, String title, String subtitle,
                           boolean enabled, final Runnable action) {
        LinearLayout row = makeRow(context, title, subtitle);
        row.setTag("row:" + (title + " " + (subtitle == null ? "" : subtitle)).toLowerCase(Locale.ROOT));
        TextView chevron = new TextView(context);
        chevron.setText("‹");
        chevron.setTextSize(22);
        chevron.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteGrayText2));
        chevron.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams chevronParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        chevronParams.setMarginEnd(AndroidUtilities.dp(8));
        row.addView(chevron, 0, chevronParams);
        row.setFocusable(enabled);
        row.setEnabled(enabled);
        row.setAlpha(enabled ? 1f : 0.45f);
        row.setContentDescription(title
                + (subtitle != null && !subtitle.isEmpty() ? ", " + subtitle : "")
                + (enabled ? ". לחץ לפתיחה" : ". כבוי כרגע"));
        if (enabled) {
            row.setOnClickListener(v -> action.run());
        } else {
            row.setClickable(false);
        }
        addRowWithDivider(row);
    }

    // ---- themed dialog fields ----

    private EditText makeDialogEditText(Context context, String hint, String description) {
        EditText editText = new EditText(context);
        editText.setHint(hint);
        editText.setSingleLine(true);
        editText.setTextSize(16);
        editText.setTextColor(getThemedColor(Theme.key_dialogTextBlack));
        editText.setHintTextColor(getThemedColor(Theme.key_dialogTextHint));
        editText.setPadding(AndroidUtilities.dp(4), AndroidUtilities.dp(10),
                AndroidUtilities.dp(4), AndroidUtilities.dp(10));
        editText.setContentDescription(description);
        return editText;
    }

    private LinearLayout makeDialogContainer(Context context) {
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        layout.setPadding(AndroidUtilities.dp(20), AndroidUtilities.dp(4),
                AndroidUtilities.dp(20), AndroidUtilities.dp(4));
        return layout;
    }

    private TextView makeDialogLabel(Context context, String text) {
        TextView label = new TextView(context);
        label.setText(text);
        label.setTextSize(14);
        label.setTextColor(getThemedColor(Theme.key_dialogTextBlack));
        label.setPadding(0, AndroidUtilities.dp(10), 0, 0);
        return label;
    }

    // ---- subtitles ----

    private String fakeHoursSubtitle() {
        int from = MeowSettings.fakeFromHour();
        int to = MeowSettings.fakeToHour();
        if (from == to) {
            return "לא הוגדר חלון שעות — המתג לא יעשה כלום עד שתגדיר";
        }
        return "מ־" + twoDigits(from) + ":00 עד " + twoDigits(to) + ":00";
    }

    private static String twoDigits(int value) {
        return value < 10 ? "0" + value : String.valueOf(value);
    }

    private String pickerSubtitle(int mode) {
        int count;
        switch (mode) {
            case MODE_GHOST:
                count = MeowSettings.countDialogFlag("ghost:", currentAccount);
                break;
            case MODE_TYPING_HIDDEN:
                count = MeowSettings.countDialogFlag("typing_hidden:", currentAccount);
                break;
            case MODE_LOCKED:
                count = MeowSettings.countDialogFlag("locked:", currentAccount);
                break;
            case MODE_ALIAS:
                count = MeowSettings.countAliases(currentAccount);
                break;
            default:
                count = 0;
        }
        return count == 0 ? "לא נבחרו צ׳אטים" : "נבחרו " + count + " צ׳אטים";
    }

    private boolean isSelected(int mode, long dialogId) {
        switch (mode) {
            case MODE_GHOST:
                return MeowSettings.isGhostDialog(currentAccount, dialogId);
            case MODE_TYPING_HIDDEN:
                return MeowSettings.isTypingHiddenDialog(currentAccount, dialogId);
            case MODE_LOCKED:
                return MeowSettings.isLockedDialog(currentAccount, dialogId);
            case MODE_ALIAS:
                return !MeowSettings.alias(currentAccount, dialogId).isEmpty();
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

    // ---- dialog picker (searchable, toggles in place, no close/reopen) ----

    private ArrayList<Long> allDialogIds() {
        ArrayList<Long> ids = new ArrayList<>();
        ArrayList<TLRPC.Dialog> dialogs =
                MessagesController.getInstance(currentAccount).getAllDialogs();
        if (dialogs == null) return ids;
        // copy: the live list can change under us
        for (TLRPC.Dialog dialog : new ArrayList<>(dialogs)) {
            if (dialog == null || dialog.id == 0 || dialog.isFolder) continue;
            ids.add(dialog.id);
        }
        return ids;
    }

    private String dialogName(long dialogId) {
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
            if (chat != null && chat.title != null && !chat.title.isEmpty()) return chat.title;
        }
        return "צ׳אט " + dialogId;
    }

    private String dialogTypeName(long dialogId) {
        if (DialogObject.isEncryptedDialog(dialogId)) return "צ׳אט סודי";
        if (dialogId > 0) return "אישי";
        TLRPC.Chat chat = MessagesController.getInstance(currentAccount).getChat(-dialogId);
        if (chat == null) return "קבוצה";
        if (ChatObject.isChannel(chat) && !chat.megagroup) return "ערוץ";
        return "קבוצה";
    }

    private void showDialogPicker(final String title, final int mode) {
        Context context = getParentActivity();
        if (context == null) return;
        final ArrayList<Long> ids = allDialogIds();
        if (ids.isEmpty()) {
            AlertDialog.Builder builder = new AlertDialog.Builder(context);
            builder.setTitle(title);
            builder.setMessage("אין צ׳אטים טעונים להצגה. פתח את רשימת הצ׳אטים ונסה שוב.");
            builder.setPositiveButton("הבנתי", null);
            showDialog(builder.create());
            return;
        }

        LinearLayout container = makeDialogContainer(context);
        final EditText search = makeDialogEditText(context, "חיפוש צ׳אט…", "חיפוש צ׳אט");
        container.addView(search);
        final TextView countView = new TextView(context);
        countView.setTextSize(13);
        countView.setTextColor(getThemedColor(Theme.key_dialogTextHint));
        countView.setPadding(0, AndroidUtilities.dp(6), 0, AndroidUtilities.dp(2));
        container.addView(countView);

        ScrollView listScroll = new ScrollView(context);
        final LinearLayout list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        listScroll.addView(list, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        container.addView(listScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, AndroidUtilities.dp(420)));

        final Runnable[] renderRef = new Runnable[1];
        renderRef[0] = () -> {
            String query = search.getText().toString().trim().toLowerCase(Locale.ROOT);
            list.removeAllViews();
            int rendered = 0;
            int matched = 0;
            for (long id : ids) {
                String name = dialogName(id);
                String alias = mode == MODE_ALIAS ? MeowSettings.alias(currentAccount, id) : "";
                if (!query.isEmpty()
                        && !name.toLowerCase(Locale.ROOT).contains(query)
                        && !alias.toLowerCase(Locale.ROOT).contains(query)) {
                    continue;
                }
                matched++;
                if (rendered >= PICKER_MAX_RENDERED) continue;
                rendered++;
                list.addView(makePickerRow(context, mode, id, name, alias, countView, renderRef[0]),
                        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT));
            }
            String countText = pickerSubtitle(mode);
            if (matched > rendered) {
                countText += " · מציג " + rendered + " מתוך " + matched + ", חפש כדי לצמצם";
            } else if (matched == 0) {
                countText += " · לא נמצא צ׳אט מתאים";
            }
            countView.setText(countText);
        };
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                renderRef[0].run();
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        renderRef[0].run();

        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setTitle(title);
        builder.setView(container);
        builder.setNegativeButton("סגור", null);
        builder.setOnDismissListener(dialog -> {
            if (contentLayout != null) buildContent(contentLayout.getContext());
        });
        showDialog(builder.create());
    }

    private LinearLayout makePickerRow(Context context, int mode, long dialogId, String name,
                                       String alias, TextView countView, Runnable rerender) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setPadding(AndroidUtilities.dp(4), AndroidUtilities.dp(10),
                AndroidUtilities.dp(4), AndroidUtilities.dp(10));
        row.setBackground(rowBackground());
        row.setMinimumHeight(AndroidUtilities.dp(52));
        row.setFocusable(true);

        LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        TextView nameView = new TextView(context);
        nameView.setGravity(Gravity.RIGHT);
        nameView.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        nameView.setText(name);
        nameView.setTextSize(16);
        nameView.setSingleLine(true);
        nameView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        nameView.setTextColor(getThemedColor(Theme.key_dialogTextBlack));
        texts.addView(nameView);
        TextView typeView = new TextView(context);
        typeView.setGravity(Gravity.RIGHT);
        typeView.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        String subtitle = dialogTypeName(dialogId);
        if (mode == MODE_ALIAS && !alias.isEmpty()) subtitle += " · כינוי: " + alias;
        typeView.setText(subtitle);
        typeView.setTextSize(13);
        typeView.setSingleLine(true);
        typeView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        typeView.setTextColor(getThemedColor(Theme.key_dialogTextHint));
        texts.addView(typeView);
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (mode == MODE_ALIAS) {
            TextView chevron = new TextView(context);
            chevron.setText("‹");
            chevron.setTextSize(22);
            chevron.setTextColor(getThemedColor(Theme.key_dialogTextHint));
            chevron.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams chevronParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            chevronParams.setMarginEnd(AndroidUtilities.dp(8));
            row.addView(chevron, 0, chevronParams);
            row.setContentDescription(name + ", " + subtitle + ". לחץ לעריכת כינוי");
            row.setOnClickListener(v -> showAliasDialog(dialogId, rerender));
        } else {
            final Switch switchView = makeSwitch(context);
            switchView.setChecked(isSelected(mode, dialogId), false);
            switchView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            switchView.setFocusable(false);
            LinearLayout.LayoutParams switchParams = new LinearLayout.LayoutParams(
                    AndroidUtilities.dp(44), AndroidUtilities.dp(28));
            switchParams.setMarginEnd(AndroidUtilities.dp(12));
            row.addView(switchView, 0, switchParams);
            row.setContentDescription(name + ", " + subtitle
                    + (switchView.isChecked() ? ", נבחר" : ", לא נבחר"));
            final String rowSubtitle = subtitle;
            switchView.setOnCheckedChangeListener((view, isChecked) -> {
                if (mode == MODE_GHOST) MeowSettings.setGhostDialog(currentAccount, dialogId, isChecked);
                else if (mode == MODE_TYPING_HIDDEN) MeowSettings.setTypingHiddenDialog(currentAccount, dialogId, isChecked);
                else if (mode == MODE_LOCKED) MeowSettings.setLockedDialog(currentAccount, dialogId, isChecked);
                row.setContentDescription(name + ", " + rowSubtitle + (isChecked ? ", נבחר" : ", לא נבחר"));
                countView.setText(pickerSubtitle(mode));
            });
            row.setOnClickListener(v -> switchView.setChecked(!switchView.isChecked(), true));
        }
        return row;
    }

    private void showAliasDialog(final long dialogId, final Runnable onSaved) {
        Context context = getParentActivity();
        if (context == null) return;
        LinearLayout container = makeDialogContainer(context);
        final EditText editText = makeDialogEditText(context, "כינוי מקומי", "כינוי מקומי");
        editText.setText(MeowSettings.alias(currentAccount, dialogId));
        editText.setSelection(editText.getText().length());
        container.addView(editText);

        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setTitle("כינוי ל" + dialogName(dialogId));
        builder.setMessage("השאר ריק כדי למחוק את הכינוי. הכינוי נשמר רק במכשיר הזה.");
        builder.setView(container);
        builder.setPositiveButton("שמור", (dialog, which) -> {
            MeowSettings.setAlias(currentAccount, dialogId, editText.getText().toString());
            if (onSaved != null) onSaved.run();
        });
        builder.setNegativeButton("ביטול", null);
        showDialog(builder.create());
    }

    // ---- fake hours ----

    private void showFakeHoursDialog() {
        Context context = getParentActivity();
        if (context == null) return;
        LinearLayout layout = makeDialogContainer(context);
        layout.addView(makeDialogLabel(context, "מהשעה (0–23)"));
        final EditText fromEdit = makeDialogEditText(context, "0–23", "מהשעה");
        fromEdit.setInputType(InputType.TYPE_CLASS_NUMBER);
        fromEdit.setText(String.valueOf(MeowSettings.fakeFromHour()));
        layout.addView(fromEdit);
        layout.addView(makeDialogLabel(context, "עד השעה (0–23)"));
        final EditText toEdit = makeDialogEditText(context, "0–23", "עד השעה");
        toEdit.setInputType(InputType.TYPE_CLASS_NUMBER);
        toEdit.setText(String.valueOf(MeowSettings.fakeToHour()));
        layout.addView(toEdit);

        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setTitle("שעות אי־חיבור");
        builder.setMessage("בחלון הזה תיראה לא מחובר. אפשר לחצות חצות, למשל מ־23 עד 7. אותה שעה בשני הצדדים = אין חלון.");
        builder.setView(layout);
        builder.setPositiveButton("שמור", null);
        builder.setNegativeButton("ביטול", null);
        AlertDialog dialog = builder.create();
        showDialog(dialog);
        View positive = dialog.getButton(DialogInterface.BUTTON_POSITIVE);
        if (positive != null) {
            positive.setOnClickListener(v -> {
                Integer from = parseHour(fromEdit.getText().toString());
                Integer to = parseHour(toEdit.getText().toString());
                if (from == null || to == null) {
                    Toast.makeText(context, "יש להזין שעה בין 0 ל־23", Toast.LENGTH_SHORT).show();
                    return; // keep the dialog open so the input is not lost
                }
                MeowSettings.setFakeHours(from, to);
                dialog.dismiss();
                if (contentLayout != null) buildContent(contentLayout.getContext());
            });
        }
    }

    private static Integer parseHour(String text) {
        if (text == null) return null;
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
        if (context == null) return;
        LinearLayout layout = makeDialogContainer(context);
        layout.addView(makeDialogLabel(context, "קוד חירום חדש (לפחות " + MeowSettings.EMERGENCY_CODE_MIN_LENGTH + " תווים)"));
        final EditText editText = makeDialogEditText(context, "קוד חירום", "קוד חירום חדש");
        editText.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        layout.addView(editText);
        layout.addView(makeDialogLabel(context, "אישור הקוד"));
        final EditText confirmText = makeDialogEditText(context, "הקלד שוב את הקוד", "אישור קוד חירום");
        confirmText.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        layout.addView(confirmText);

        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setTitle("קוד חירום");
        builder.setMessage("הקלדת הקוד בחיפוש הצ׳אטים מכסה את רשימת הצ׳אטים במסך ״אין צ׳אטים״ עד סגירת האפליקציה לגמרי. זה כיסוי זמני בלבד — שום דבר לא נמחק, והתראות והגדרות עדיין נגישים. הקוד נשמר מגובב עם מלח (PBKDF2), לא כטקסט גלוי."
                + (MeowSettings.hasEmergencyCode() ? "\nכבר מוגדר קוד; קוד חדש יחליף אותו." : ""));
        builder.setView(layout);
        builder.setPositiveButton("שמור", null);
        if (MeowSettings.hasEmergencyCode()) {
            builder.setNeutralButton("מחק קוד", (dialog, which) -> {
                MeowSettings.clearEmergencyCode();
                Toast.makeText(context, "קוד החירום נמחק", Toast.LENGTH_SHORT).show();
                if (contentLayout != null) buildContent(contentLayout.getContext());
            });
        }
        builder.setNegativeButton("ביטול", null);
        AlertDialog dialog = builder.create();
        showDialog(dialog);
        View positive = dialog.getButton(DialogInterface.BUTTON_POSITIVE);
        if (positive != null) {
            positive.setOnClickListener(v -> {
                String code = editText.getText().toString().trim();
                String confirm = confirmText.getText().toString().trim();
                if (code.length() < MeowSettings.EMERGENCY_CODE_MIN_LENGTH) {
                    Toast.makeText(context,
                            "הקוד קצר מדי — לפחות " + MeowSettings.EMERGENCY_CODE_MIN_LENGTH + " תווים",
                            Toast.LENGTH_LONG).show();
                    return;
                }
                if (!code.equals(confirm)) {
                    Toast.makeText(context, "הקודים לא זהים, נסה שוב", Toast.LENGTH_LONG).show();
                    return;
                }
                if (!MeowSettings.setEmergencyCode(code)) {
                    Toast.makeText(context, "שמירת הקוד נכשלה", Toast.LENGTH_LONG).show();
                    return;
                }
                Toast.makeText(context, "קוד החירום נשמר", Toast.LENGTH_SHORT).show();
                dialog.dismiss();
                if (contentLayout != null) buildContent(contentLayout.getContext());
            });
        }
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
            if (contentLayout != null) buildContent(contentLayout.getContext());
        });
        builder.setNegativeButton("ביטול", null);
        showDialog(builder.create());
    }

    // ---- how others see me ----

    private String describePrivacyRules(ArrayList<TLRPC.PrivacyRule> rules) {
        if (rules == null || rules.isEmpty()) return "לא ידוע";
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
        return sb.length() == 0 ? "לא ידוע" : sb.toString();
    }

    private void showHowOthersSeeMe() {
        Context context = getParentActivity();
        if (context == null || howOthersLoading) return;
        howOthersLoading = true;
        final AlertDialog progress = new AlertDialog(context, AlertDialog.ALERT_TYPE_SPINNER);
        progress.setMessage("בודק את הגדרות הפרטיות…");
        progress.setCanCancel(true);
        final boolean[] cancelled = {false};
        final int[] doneRef = {0};
        progress.setOnDismissListener(dialog -> {
            howOthersLoading = false;
            if (doneRef[0] < 3) cancelled[0] = true;
        });
        showDialog(progress);

        final String[] labels = {"מספר טלפון", "תמונת פרופיל", "נראה לאחרונה"};
        final TLRPC.InputPrivacyKey[] keys = {
                new TLRPC.TL_inputPrivacyKeyPhoneNumber(),
                new TLRPC.TL_inputPrivacyKeyProfilePhoto(),
                new TLRPC.TL_inputPrivacyKeyStatusTimestamp()
        };
        final String[] results = new String[3];
        final int[] done = doneRef;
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
                    howOthersLoading = false;
                    if (cancelled[0]) return;
                    try {
                        progress.dismiss();
                    } catch (Exception ignore) {}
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

    private static String[] meowCheckedLabels(String[] labels, int checked) {
        String[] out = new String[labels.length];
        for (int i = 0; i < labels.length; i++) {
            out[i] = (i == checked ? "✓ " : "") + labels[i];
        }
        return out;
    }

    private void showAutoReactDelayPicker() {
        Context context = getParentActivity();
        if (context == null) return;
        final int[] options = {0, 1, 2, 3, 5, 10, 30, 60};
        String[] labels = new String[options.length];
        int checked = 0;
        for (int i = 0; i < options.length; i++) {
            labels[i] = options[i] + " שניות" + (options[i] == 0 ? " (מיד)" : "");
            if (options[i] == MeowSettings.autoReactDelaySec()) checked = i;
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setTitle("זמן השהיית ריאקשן אוטומטי");
        builder.setItems(meowCheckedLabels(labels, checked), (dialog, which) -> {
            MeowSettings.setAutoReactDelaySec(options[which]);
            dialog.dismiss();
            if (contentLayout != null) buildContent(contentLayout.getContext());
        });
        builder.setNegativeButton("ביטול", null);
        showDialog(builder.create());
    }

    private void showUpdateFreqPicker() {
        Context context = getParentActivity();
        if (context == null) return;
        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setTitle("תדירות בדיקת עדכונים");
        builder.setItems(meowCheckedLabels(UPDATE_FREQ_NAMES, MeowSettings.updateFreq()), (dialog, which) -> {
            MeowSettings.setUpdateFreq(which);
            dialog.dismiss();
            if (contentLayout != null) buildContent(contentLayout.getContext());
        });
        builder.setNegativeButton("ביטול", null);
        showDialog(builder.create());
    }

    private void manualUpdateCheck() {
        Context context = getParentActivity();
        if (context == null) return;
        Toast.makeText(context, "בודק עדכון…", Toast.LENGTH_SHORT).show();
        MeowSettings.setLastUpdateCheck(System.currentTimeMillis());
        MeowUpdateChecker.check((current, latest) -> {
            Context ctx = getParentActivity();
            if (ctx == null) return;
            AlertDialog.Builder builder = new AlertDialog.Builder(ctx);
            if (latest <= 0) {
                builder.setTitle("בדיקת עדכון");
                builder.setMessage("לא הצלחתי לבדוק כרגע. בדוק חיבור לאינטרנט ונסה שוב.");
                builder.setPositiveButton("סגור", null);
            } else if (latest > current) {
                builder.setTitle("יש גרסה חדשה 🎉");
                builder.setMessage("גרסת קוד " + latest + " יצאה (אצלך מותקנת " + current + ").\nההורדה מהערוץ הרשמי של MeowGram.");
                builder.setPositiveButton("לערוץ להורדה", (dialog, which) -> openLink(MeowUpdateChecker.CHANNEL_URL));
                builder.setNegativeButton("אחר כך", null);
            } else {
                builder.setTitle("אתה מעודכן ✅");
                builder.setMessage("מותקנת אצלך הגרסה האחרונה (קוד " + current + ").");
                builder.setPositiveButton("סגור", null);
            }
            showDialog(builder.create());
        });
    }

    private void openLink(String url) {
        try {
            Browser.openUrl(getParentActivity(), url);
        } catch (Exception e) {
            try {
                Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
                getParentActivity().startActivity(intent);
            } catch (Exception ignored) {
                Toast.makeText(getParentActivity(), url, Toast.LENGTH_LONG).show();
            }
        }
    }

    private void showVoiceEffectPicker() {
        Context context = getParentActivity();
        if (context == null) return;
        CharSequence[] items = new CharSequence[VOICE_EFFECT_NAMES.length];
        int current = MeowSettings.voiceEffect();
        for (int i = 0; i < VOICE_EFFECT_NAMES.length; i++) {
            items[i] = i == current ? "✓ " + VOICE_EFFECT_NAMES[i] : VOICE_EFFECT_NAMES[i];
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setTitle("אפקט קול להודעות קוליות");
        builder.setItems(items, (dialog, which) -> {
            MeowSettings.setVoiceEffect(which);
            if (contentLayout != null) buildContent(contentLayout.getContext());
        });
        builder.setNegativeButton("ביטול", null);
        showDialog(builder.create());
    }

    private void showCallVoiceEffectPicker() {
        Context context = getParentActivity();
        if (context == null) return;
        CharSequence[] items = new CharSequence[VOICE_EFFECT_NAMES.length];
        int current = MeowSettings.callVoiceEffect();
        for (int i = 0; i < VOICE_EFFECT_NAMES.length; i++) {
            items[i] = i == current ? "✓ " + VOICE_EFFECT_NAMES[i] : VOICE_EFFECT_NAMES[i];
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setTitle("משנה קול לשיחות");
        builder.setItems(items, (dialog, which) -> {
            MeowSettings.setCallVoiceEffect(which);
            if (contentLayout != null) buildContent(contentLayout.getContext());
        });
        builder.setNegativeButton("ביטול", null);
        showDialog(builder.create());
    }

    // ---- launcher icon (with preview) ----

    private Drawable iconPreview(Context context, String iconClass) {
        try {
            PackageManager pm = context.getPackageManager();
            ComponentName component = new ComponentName(context.getPackageName(), iconClass);
            int flags = Build.VERSION.SDK_INT >= 24 ? PackageManager.MATCH_DISABLED_COMPONENTS : 0;
            return pm.getActivityInfo(component, flags).loadIcon(pm);
        } catch (Exception e) {
            return null;
        }
    }

    private void showIconPicker() {
        Context context = getParentActivity();
        if (context == null) return;
        LinearLayout container = makeDialogContainer(context);
        String current = MeowSettings.iconChoice();
        final AlertDialog[] dialogRef = new AlertDialog[1];
        for (int i = 0; i < ICON_CLASSES.length; i++) {
            final String iconClass = ICON_CLASSES[i];
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            row.setPadding(AndroidUtilities.dp(4), AndroidUtilities.dp(8),
                    AndroidUtilities.dp(4), AndroidUtilities.dp(8));
            row.setBackground(rowBackground());
            row.setMinimumHeight(AndroidUtilities.dp(56));
            row.setFocusable(true);
            Drawable preview = iconPreview(context, iconClass);
            if (preview != null) {
                ImageView image = new ImageView(context);
                image.setImageDrawable(preview);
                image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                LinearLayout.LayoutParams imageParams = new LinearLayout.LayoutParams(
                        AndroidUtilities.dp(44), AndroidUtilities.dp(44));
                imageParams.setMarginEnd(AndroidUtilities.dp(12));
                row.addView(image, imageParams);
            }
            TextView name = new TextView(context);
            name.setText(ICON_NAMES[i]);
            name.setTextSize(16);
            name.setTextColor(getThemedColor(Theme.key_dialogTextBlack));
            name.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            if (iconClass.equals(current)) {
                TextView check = new TextView(context);
                check.setText("✓");
                check.setTextSize(18);
                check.setTextColor(getThemedColor(Theme.key_dialogTextBlack));
                check.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                row.addView(check);
            }
            row.setContentDescription("אייקון " + ICON_NAMES[i]
                    + (iconClass.equals(current) ? ", נבחר כרגע" : ""));
            row.setOnClickListener(v -> {
                if (dialogRef[0] != null) dialogRef[0].dismiss();
                applyIcon(iconClass);
            });
            container.addView(row, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setTitle("אייקון האפליקציה");
        builder.setView(container);
        builder.setNegativeButton("ביטול", null);
        dialogRef[0] = builder.create();
        showDialog(dialogRef[0]);
    }

    private void applyIcon(String chosenClass) {
        Context context = getParentActivity();
        if (context == null) return;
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
        if (contentLayout != null) buildContent(contentLayout.getContext());
    }
}
