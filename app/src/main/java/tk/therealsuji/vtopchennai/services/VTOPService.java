package tk.therealsuji.vtopchennai.services;

import android.annotation.SuppressLint;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.os.Binder;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.Base64;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

import com.google.firebase.analytics.FirebaseAnalytics;
import com.google.firebase.crashlytics.FirebaseCrashlytics;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.annotations.NonNull;
import io.reactivex.rxjava3.core.CompletableObserver;
import io.reactivex.rxjava3.core.Observable;
import io.reactivex.rxjava3.core.Observer;
import io.reactivex.rxjava3.disposables.CompositeDisposable;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.schedulers.Schedulers;
import tk.therealsuji.vtopchennai.R;
import tk.therealsuji.vtopchennai.helpers.AppDatabase;
import tk.therealsuji.vtopchennai.helpers.AcademicCalendarStore;
import tk.therealsuji.vtopchennai.helpers.GradeHistoryStore;
import tk.therealsuji.vtopchennai.helpers.NotificationHelper;
import tk.therealsuji.vtopchennai.helpers.SettingsRepository;
import tk.therealsuji.vtopchennai.interfaces.AttendanceDao;
import tk.therealsuji.vtopchennai.interfaces.CoursesDao;
import tk.therealsuji.vtopchennai.interfaces.ExamsDao;
import tk.therealsuji.vtopchennai.interfaces.MarksDao;
import tk.therealsuji.vtopchennai.interfaces.StaffDao;
import tk.therealsuji.vtopchennai.interfaces.TimetableDao;
import tk.therealsuji.vtopchennai.models.Attendance;
import tk.therealsuji.vtopchennai.models.AttendanceDetail;
import tk.therealsuji.vtopchennai.models.Course;
import tk.therealsuji.vtopchennai.models.CumulativeMark;
import tk.therealsuji.vtopchennai.models.Exam;
import tk.therealsuji.vtopchennai.models.Mark;
import tk.therealsuji.vtopchennai.models.Slot;
import tk.therealsuji.vtopchennai.models.Staff;
import tk.therealsuji.vtopchennai.models.Timetable;

public class VTOPService extends Service {
    public static final int CAPTCHA_DEFAULT = 1;
    public static final int CAPTCHA_GRECATPCHA = 2;

    public static final String EXTRA_GRADE_HISTORY = "grade_history_mode";
    public static final String EXTRA_GRADE_HISTORY_SEMESTER = "grade_history_semester";
    public static final String EXTRA_GRADE_HISTORY_SEMESTER_NAME = "grade_history_semester_name";
    public static final String EXTRA_FAST_SYNC_ITEMS = "fast_sync_items";
    public static final String EXTRA_ACADEMIC_CALENDAR = "academic_calendar_mode";

    public static final String SYNC_ATTENDANCE = "attendance";
    public static final String SYNC_MARKS = "marks";
    public static final String SYNC_PERFORMANCE = "performance";
    public static final String SYNC_EXAMS = "exams";
    public static final String SYNC_BASIC = "basic";
    public static final String SYNC_GRADE_HISTORY = "grade_history";
    public static final String SYNC_JOURNEY = "journey";
    public static final String SYNC_OTHER = "other";
    public static final String SYNC_BASIC_MORE = "basic_more";
    public static final String SYNC_COURSES = "courses";
    public static final String SYNC_TIMETABLE = "timetable";
    public static final String SYNC_STAFF = "staff";
    public static final String SYNC_ACADEMIC_CALENDAR = "academic_calendar";

    private static final String END_SERVICE_ACTION = "END_SERVICE_ACTION";

    AppDatabase appDatabase;
    Binder serviceBinder = new ServiceBinder();
    boolean isWebViewDestroyed;
    Callback callback;
    Integer counter, maxProgress, progress;
    NotificationCompat.Builder notification;
    NotificationManager notificationManager;
    PageState pageState;
    SharedPreferences sharedPreferences;
    WebView webView;

    Map<Integer, Course> theoryCourses, labCourses, projectCourses;
    Map<String, CumulativeMark> cumulativeMarks;
    Map<String, Slot> theorySlots, labSlots, projectSlots;
    Map<String, String> semesters;
    String username, password, semesterID;
    CompositeDisposable compositeDisposable;

    boolean gradeHistoryMode;
    String gradeHistorySemesterId;
    String gradeHistorySemesterName;

    boolean academicCalendarMode;
    boolean academicCalendarFromGlobal;
    boolean academicCalendarFromFastSync;
    boolean academicCalendarFinished;

    // True while an on-demand scrape (grade history / academic calendar) is
    // refreshing the semester list at HOME before it starts, so every sync —
    // not just global/Fast Sync — picks up newly added semesters without the
    // user having to sign in again. Cleared when the refresh completes (or
    // fails, best-effort) and the pending scrape resumes; see setSemester().
    boolean semesterRefreshResumePending;

    boolean fastSyncMode;
    final java.util.Set<String> fastSyncItems = new java.util.HashSet<>();
    final java.util.Set<String> fastSyncDone = new java.util.HashSet<>();
    // Consecutive error() reload-retries in fast-sync mode; reset on every
    // completed stage. Without a cap, a deterministic stage failure loops
    // login -> stage -> fail forever (until the fragment watchdog kills us).
    int fastSyncErrorRetries;
    // True when the intent directly asked for grade history (its own Fast
    // Sync row), as opposed to grade history bundled silently by the
    // Academic Journey row. Journey-bundled scans run "light" (no per-course
    // detail requests) — see scanNextGradeHistorySemester().
    boolean fastSyncDirectGradeHistory;

    // Token for the captcha-step watchdogs: bumped whenever a captcha-step
    // callback fires (or the flow advances), so a watchdog scheduled by a
    // step whose evaluateJavascript callback was dropped (page navigated
    // mid-call) can detect it and retry instead of stalling the sync at
    // the login page until the UI watchdog fires.
    volatile int captchaStepToken;

    public void clearCallback() {
        this.callback = null;
    }

    @Override
    public void onCreate() {
        Intent endServiceIntent = new Intent(this, VTOPService.class);
        endServiceIntent.setAction(END_SERVICE_ACTION);
        PendingIntent endServicePendingIntent = PendingIntent.getService(
                this,
                0,
                endServiceIntent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_CANCEL_CURRENT
        );

        NotificationHelper notificationHelper = new NotificationHelper(getApplicationContext());
        this.notificationManager = notificationHelper.getManager();

        this.notification = notificationHelper.notifySync(null, null);
        this.notification.addAction(R.drawable.ic_close, getString(R.string.cancel), endServicePendingIntent);
        this.notification.setOngoing(true);
        this.notification.setProgress(0, 0, true);

        this.appDatabase = AppDatabase.getInstance(getApplicationContext());
        this.sharedPreferences = SettingsRepository.getSharedPreferences(getApplicationContext());
        this.compositeDisposable = new CompositeDisposable();

        this.createWebView();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return serviceBinder;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent.getAction() != null && intent.getAction().equals(END_SERVICE_ACTION)) {
            this.endService(true);
            this.notificationManager.cancel(SettingsRepository.NOTIFICATION_ID_VTOP_DOWNLOAD);  // In case the notification isn't removed for some reason
        } else {
            this.startForeground(SettingsRepository.NOTIFICATION_ID_VTOP_DOWNLOAD, this.notification.build());

            this.counter = 0;
            this.maxProgress = 12;

            this.academicCalendarMode = intent.getBooleanExtra(EXTRA_ACADEMIC_CALENDAR, false);
            this.academicCalendarFromGlobal = false;
            this.academicCalendarFromFastSync = false;
            this.gradeHistoryMode = intent.getBooleanExtra(EXTRA_GRADE_HISTORY, false);
            this.gradeHistorySemesterId = intent.getStringExtra(EXTRA_GRADE_HISTORY_SEMESTER);
            this.gradeHistorySemesterName = intent.getStringExtra(EXTRA_GRADE_HISTORY_SEMESTER_NAME);
            this.semesterRefreshResumePending = false;
            this.fastSyncMode = intent.hasExtra(EXTRA_FAST_SYNC_ITEMS);
            this.fastSyncItems.clear();
            this.fastSyncDone.clear();
            this.fastSyncErrorRetries = 0;
            if (this.fastSyncMode) {
                String items = intent.getStringExtra(EXTRA_FAST_SYNC_ITEMS);
                if (items != null) {
                    for (String item : items.split(",")) {
                        String trimmed = item.trim();
                        if (!trimmed.isEmpty()) this.fastSyncItems.add(trimmed);
                    }
                }
                this.fastSyncDirectGradeHistory = this.fastSyncItems.contains(SYNC_GRADE_HISTORY);
                expandFastSyncDependencies();
            }

            SharedPreferences encryptedSharedPreferences = SettingsRepository.getEncryptedSharedPreferences(getApplicationContext());

            if (encryptedSharedPreferences == null) {
                error(102, "Failed to fetch credentials.");
            } else {
                this.username = encryptedSharedPreferences.getString("username", null);
                this.password = encryptedSharedPreferences.getString("password", null);
                this.reloadPage("/login", true);
            }
        }

        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        this.compositeDisposable.dispose();
        super.onDestroy();
    }

    /**
     * Function to create a fresh WebView
     */
    @SuppressLint("SetJavaScriptEnabled")
    private void createWebView() {
        String authorisedUserAgent = this.sharedPreferences.getString("authorisedUserAgent", null);

        this.webView = new WebView(getApplicationContext());
        this.webView.addJavascriptInterface(this, "Android");
        this.webView.getSettings().setJavaScriptEnabled(true);
        // Never serve VTOP from the HTTP cache: this WebView is a fresh
        // browser per sync session and stale cached pages/responses make
        // the portal appear not to open.
        this.webView.getSettings().setCacheMode(WebSettings.LOAD_NO_CACHE);
        this.webView.getSettings().setUserAgentString(authorisedUserAgent);
        // WebView timers are process-global; make sure no earlier pause
        // (e.g. a previous sync's teardown) leaves this page's JS timers
        // frozen.
        this.webView.resumeTimers();
        this.webView.setBackgroundColor(Color.TRANSPARENT);
        this.webView.setHorizontalScrollBarEnabled(false);
        this.webView.setVerticalScrollBarEnabled(false);
        this.webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                /*
                 *  JSON response format
                 *  {
                 *      "page_type": "LANDING"|"HOME"|"LOGIN"
                 *  }
                 */
                view.evaluateJavascript("(function() {" +
                        "const response = {" +
                        "   page_type: 'LANDING'" +
                        "};" +
                        "if (document.body === null) {" +
                        "   response.page_type = 'BODY_NOT_READY';" +
                        "} else if (document.querySelectorAll('input[id=\"authorizedIDX\"]').length === 1) {" +
                        "   response.page_type = 'HOME';" +
                        "} else if (document.querySelectorAll('form[id=\"vtopLoginForm\"]').length === 1) {" +
                        "   response.page_type = 'LOGIN';" +
                        "}" +
                        "return response;" +
                        "})();", responseString -> {
                    try {
                        JSONObject response = new JSONObject(responseString);
                        String pageType = response.getString("page_type");
                        android.util.Log.d("VTOPService", "pageFinished type=" + pageType + " state=" + pageState + " url=" + url);

                        switch (pageType) {
                            case "LANDING":
                                if (counter >= 10) {
                                    error(101, "Couldn't connect to the server.");
                                    endService(true);
                                    return;
                                }

                                openSignIn();
                                ++counter;

                                pageState = PageState.LANDING;
                                break;
                            case "LOGIN":
                                if (pageState == PageState.LOGIN) {
                                    break;
                                }

                                getCaptchaType();
                                pageState = PageState.LOGIN;
                                break;
                            case "HOME":
                                if (pageState == PageState.HOME) {
                                    break;
                                }

                                // Every sync refreshes the semester list first
                                // (new semesters appear without re-login). Global
                                // and Fast Sync already flow through getSemesters();
                                // the on-demand scrapes resume afterwards via
                                // setSemester() / resumeAfterFailedSemesterRefresh().
                                VTOPService.this.semesterRefreshResumePending = academicCalendarMode || gradeHistoryMode;
                                getSemesters();
                                pageState = PageState.HOME;
                                break;
                            case "BODY_NOT_READY":
                                break;
                            default:
                                throw new Error("Unknown page exception.");
                        }
                    } catch (JSONException e) {
                        Toast.makeText(VTOPService.this, "Error: " + e.getLocalizedMessage(), Toast.LENGTH_SHORT).show();
                    }
                });
            }
        });
    }

    /**
     * VTOP randomly blocks user agents (I'm guessing to prevent people from using this app).
     * If a user agent is blocked, a new authorised one is fetched from my server and stored in shared preferences.
     */
    private void updateUserAgent() {
        SettingsRepository.fetchAboutJson(false)
                .subscribe(new Observer<JSONObject>() {
                    @Override
                    public void onSubscribe(@NonNull Disposable d) {
                        compositeDisposable.add(d);
                    }

                    @Override
                    public void onNext(@NonNull JSONObject about) {
                        try {
                            String authorisedUserAgent = about.getString("authorisedUserAgent");
                            sharedPreferences.edit().putString("authorisedUserAgent", authorisedUserAgent).apply();
                            webView.getSettings().setUserAgentString(authorisedUserAgent);
                        } catch (Exception ignored) {
                        }
                    }

                    @Override
                    public void onError(@NonNull Throwable e) {
                    }

                    @Override
                    public void onComplete() {
                        reloadPage("/login", true);
                    }
                });
    }

    /**
     * Function to brutally destroy the WebView
     */
    private void destroyWebView() {
        if (this.webView == null) {
            this.isWebViewDestroyed = true;
            return;
        }

        this.webView.onPause();
        this.webView.removeAllViews();
        this.webView.destroyDrawingCache();
        // NOTE: do not call pauseTimers() here — it pauses timers for ALL
        // WebViews in the process (including the next sync's fresh WebView
        // and any reCaptcha WebView), which previously had to be fixed up by
        // a process restart ("website doesn't open" on repeat syncs).

        ViewGroup webViewParent = (ViewGroup) webView.getParent();
        if (webViewParent != null) {
            webViewParent.removeView(webView);
        }

        this.webView.destroy();
        this.isWebViewDestroyed = true;
    }

    /**
     * Function to terminate the download
     *
     * @param force If force is true, it will end the service no matter what
     */
    public void endService(boolean force) {
        if (!force && this.progress != -1) {
            return;
        }

        if (this.isWebViewDestroyed) {
            return;
        }

        this.destroyWebView();
        stopSelf();
        stopForeground(true);

        try {
            this.callback.onServiceEnd();
        } catch (Exception ignored) {
        }
    }

    /**
     * Function to reload the page after clearing all cache and history.
     */
    private void reloadPage(String path, boolean destroySession) {
        if (destroySession && !this.isWebViewDestroyed && this.webView != null) {
            // Fresh browser for a new session: destroy the previous WebView
            // entirely (the service instance survives between syncs while
            // bound, so reusing it served stale cached state across syncs).
            destroyWebView();
        }

        if (this.isWebViewDestroyed) {
            this.createWebView();
            this.isWebViewDestroyed = false;
        }

        this.pageState = null;
        this.progress = -1;

        this.notification.setContentTitle(getString(R.string.server_connect));
        this.notification.setContentText(null);
        this.notification.setProgress(0, 0, true);
        this.notificationManager.notify(SettingsRepository.NOTIFICATION_ID_VTOP_DOWNLOAD, this.notification.build());

        if (destroySession) {
            CookieManager.getInstance().removeAllCookies(null);
            CookieManager.getInstance().flush();
            this.webView.clearCache(true);
            this.webView.clearHistory();
        }

        this.webView.loadUrl(SettingsRepository.VTOP_BASE_URL + path);
    }

    /**
     * Function to update the download progress in the notification
     *
     * @param currentDownload The string ID for the current download
     */
    private void updateProgress(Integer currentDownload) {
        this.notification.setProgress(maxProgress, ++progress, false);
        this.notification.setContentText(progress + " / " + maxProgress);

        if (currentDownload != null) {
            this.notification.setContentTitle(getString(currentDownload));
        }

        this.notificationManager.notify(SettingsRepository.NOTIFICATION_ID_VTOP_DOWNLOAD, notification.build());
    }

    /**
     * Function to handle errors.
     */
    private void error(final int errorCode, final String errorMessage) {
        android.util.Log.e("VTOPService", "error " + errorCode + ": " + errorMessage + " fastSync=" + fastSyncMode + " done=" + fastSyncDone);
        Toast.makeText(getApplicationContext(), "Error " + errorCode + ". " + errorMessage, Toast.LENGTH_SHORT).show();

        if (gradeHistoryMode) {
            gradeHistoryError(errorMessage == null ? ("Error " + errorCode) : errorMessage);
        } else if (fastSyncMode && ++this.fastSyncErrorRetries > 2) {
            // Fast sync: stop retrying a consistently failing stage instead of
            // looping login -> stage -> error until the UI watchdog fires.
            // endService() (not finishFastSync()) so the UI resets via
            // onServiceEnd/onLoading(false) without a misleading "done" toast;
            // stages already completed stay saved in the DB.
            this.endService(true);
        } else {
            this.reloadPage("/login", true);
        }

        // Firebase Crashlytics Logging
        FirebaseCrashlytics crashlytics = FirebaseCrashlytics.getInstance();
        crashlytics.log("VTOP error " + errorCode + ". " + errorMessage);
    }

    /**
     * Function to open the login page.
     */
    private void openSignIn() {
        runWhenJQueryReady(this::openSignInRequest, 0);
    }

    private void runWhenJQueryReady(Runnable action, int attempts) {
        webView.evaluateJavascript("(function() { return typeof $ !== 'undefined'; })();", responseString -> {
            if ("true".equals(responseString)) {
                action.run();
            } else if (attempts < 30) {
                webView.postDelayed(() -> runWhenJQueryReady(action, attempts + 1), 250);
            } else {
                error(103, "VTOP scripts did not finish loading.");
            }
        });
    }

    private void openSignInRequest() {
        /*
         *  JSON response format
         *  {
         *      "success": true|false
         *  }
         */
        webView.evaluateJavascript("(function() {" +
                "const response = {" +
                "    success: false" +
                "};" +
                "$.ajax({" +
                "    type: 'POST'," +
                "    url: '/vtop/prelogin/setup'," +
                "    data: $('#stdForm').serialize()," +
                "    async: false," +
                "    success: function(res) {" +
                "        response.success = true;" +
                "    }" +
                "});" +
                "return response;" +
                "})();", responseString -> {
            try {
                this.reloadPage("/login", false);
            } catch (Exception e) {
                error(103, e.getLocalizedMessage());
            }
        });
    }

    /**
     * Function to get the type of captcha (Default Captcha / Google reCaptcha).
     */
    private void getCaptchaType() {
        getCaptchaType(0);
    }

    private void getCaptchaType(int attempts) {
        final int token = ++this.captchaStepToken;
        this.webView.postDelayed(() -> {
            if (token == this.captchaStepToken && this.pageState == PageState.LOGIN && !this.isWebViewDestroyed) {
                android.util.Log.d("VTOPService", "getCaptchaType callback dropped, retrying (attempt " + attempts + ")");
                if (attempts < 10) {
                    getCaptchaType(attempts + 1);
                } else {
                    error(104, "Captcha type check timed out.");
                }
            }
        }, 6000);
        /*
         *  JSON response format
         *
         *  {
         *      "captcha_type": "DEFAULT"|"GRECAPTCHA",
         *      "jquery_ready": true|false
         *  }
         */
        webView.evaluateJavascript("(function() {" +
                "const response = {" +
                "    captcha_type: 'DEFAULT'," +
                "    jquery_ready: typeof $ !== 'undefined'" +
                "};" +
                "if (response.jquery_ready && $('input[id=\"gResponse\"]').length === 1) {" +
                "   response.captcha_type = 'GRECAPTCHA';" +
                "}" +
                "return response;" +
                "})();", responseString -> {
            this.captchaStepToken++;
            try {
                JSONObject response = new JSONObject(responseString);

                if (!response.optBoolean("jquery_ready") && attempts < 30) {
                    webView.postDelayed(() -> getCaptchaType(attempts + 1), 250);
                    return;
                }

                this.notification.setContentTitle(getString(R.string.captcha_wait));
                this.notificationManager.notify(SettingsRepository.NOTIFICATION_ID_VTOP_DOWNLOAD, notification.build());

                if (response.getString("captcha_type").equals("DEFAULT")) {
                    getCaptcha();
                } else {
                    executeCaptcha();
                }
            } catch (Exception e) {
                error(104, e.getLocalizedMessage());
            }
        });
    }

    /**
     * For Default Captcha
     * Function to get the captcha from the portal's sign in page and load it into the ImageView.
     */
    private void getCaptcha() {
        getCaptcha(0);
    }

    private void getCaptcha(int attempts) {
        final int token = ++this.captchaStepToken;
        this.webView.postDelayed(() -> {
            if (token == this.captchaStepToken && this.pageState == PageState.LOGIN && !this.isWebViewDestroyed) {
                android.util.Log.d("VTOPService", "getCaptcha callback dropped, retrying (attempt " + attempts + ")");
                if (attempts < 10) {
                    getCaptcha(attempts + 1);
                } else {
                    error(105, "Captcha fetch timed out.");
                }
            }
        }, 6000);
        /*
         *  JSON response format
         *
         *  {
         *      "captcha": "data:image/png:base64, ContinuousGibberishText...."
         *  }
         */
        this.webView.evaluateJavascript("(function() {" +
                "return {" +
                "   captcha: $('#captchaBlock img').get(0).src" +
                "};" +
                "})();", responseString -> {
            this.captchaStepToken++;
            try {
                JSONObject response = new JSONObject(responseString);

                String base64Captcha = response.getString("captcha").split(",")[1];
                byte[] decodedString = Base64.decode(base64Captcha, Base64.DEFAULT);
                Bitmap decodedImage = BitmapFactory.decodeByteArray(decodedString, 0, decodedString.length);

                try {
                    this.callback.onRequestCaptcha(CAPTCHA_DEFAULT, decodedImage, null);
                } catch (Exception ignored) {
                    this.endService(true);
                }
            } catch (Exception e) {
                error(105, e.getLocalizedMessage());
            }
        });
    }

    /**
     * For Google reCaptcha
     * Function to override the default onSubmit function and execute the captcha.
     */
    private void executeCaptcha() {
        this.captchaStepToken++;
        try {
            this.callback.onRequestCaptcha(CAPTCHA_GRECATPCHA, null, this.webView);
        } catch (Exception ignored) {
            this.endService(true);
            return;
        }

        /*
            Overriding the existing onSubmit function and attempting to render the reCaptcha
         */
        webView.evaluateJavascript("function callBuiltValidation(token) {" +
                "    Android.signIn(token);" +
                "}" +
                "(function() {" +
                "var executeInterval = setInterval(function() {" +
                "    try {" +   // typeof grecaptcha != 'undefined' always returns true for some reason
                "        grecaptcha.execute();" +
                "        clearInterval(executeInterval);" +
                "    } catch (err) {" +
                "    }" +
                "}, 500);" +
                "})();", value -> {
        });
    }

    /**
     * Function to sign in to the portal
     */
    @JavascriptInterface
    public void signIn(final String captcha) {
        this.captchaStepToken++;
        if (captcha == null || captcha.trim().isEmpty() || webView == null || isWebViewDestroyed) {
            // Leave any captcha dialog (including reCaptcha image challenges) open for the user.
            return;
        }

        this.notification.setContentTitle(getString(R.string.sign_in_attempt));
        this.notificationManager.notify(SettingsRepository.NOTIFICATION_ID_VTOP_DOWNLOAD, notification.build());

        new Handler(getApplicationContext().getMainLooper())
                .post(() -> {
                    if (webView == null || isWebViewDestroyed) {
                        return;
                    }

                    try {
                        callback.onCaptchaComplete();
                    } catch (Exception ignored) {
                    }

                    ViewGroup webViewParent = (ViewGroup) webView.getParent();
                    if (webViewParent != null) {
                        webViewParent.removeView(webView);
                    }

                    /*
                     *  JSON response format
                     *  {
                     *      "authorized": true|false,
                     *      "error_message": null,
                     *      "error_code": 0
                     *  }
                     */
                    webView.evaluateJavascript("(function() {" +
                            "if (typeof captchaInterval != 'undefined') clearInterval(captchaInterval);" +
                            "if (typeof executeInterval != 'undefined') clearInterval(executeInterval);" +
                            "$('#vtopLoginForm [name=\"username\"]').val('" + (username == null ? "" : username).replaceAll("'", "\\\\'") + "');" +
                            "$('#vtopLoginForm [name=\"password\"]').val('" + (password == null ? "" : password).replaceAll("'", "\\\\'") + "');" +
                            "$('#vtopLoginForm [name=\"captchaStr\"]').val('" + captcha.replaceAll("'", "\\\\'") + "');" +
                            "$('#vtopLoginForm [name=\"gResponse\"]').val('" + captcha.replaceAll("'", "\\\\'") + "');" +
                            "var response = {" +
                            "    authorised: false," +
                            "    error_message: null," +
                            "    error_code: 0" +
                            "};" +
                            "$.ajax({" +
                            "    type : 'POST'," +
                            "    url : '/vtop/login'," +
                            "    data : $('#vtopLoginForm').serialize()," +
                            "    async: false," +
                            "    success : function(res) {" +
                            "        if(res.search('___INTERNAL___RESPONSE___') == -1) {" +
                            "            $('#page_outline').html(res);" +
                            "            if (res.includes('authorizedIDX')) {" +
                            "                response.authorised = true;" +
                            "                return;" +
                            "            }" +
                            "            var pageContent = res.toLowerCase();" +
                            "            var invalidCaptchaRegex = new RegExp(/invalid\\s*captcha/);" +
                            "            var invalidCredentialsRegex = new RegExp(/invalid\\s*(user\\s*name|login\\s*id|user\\s*id)\\s*\\/\\s*password/);" +
                            "            var accountLockedRegex = new RegExp(/account\\s*is\\s*locked/);" +
                            "            var maxFailAttemptsRegex = new RegExp(/maximum\\s*fail\\s*attempts\\s*reached/);" +
                            "            if (invalidCaptchaRegex.test(pageContent)) {" +
                            "                response.error_message = 'Invalid Captcha';" +
                            "                response.error_code = 1;" +
                            "            } else if(invalidCredentialsRegex.test(pageContent)) {" +
                            "                response.error_message = 'Invalid Username / Password';" +
                            "                response.error_code = 2;" +
                            "            } else if(accountLockedRegex.test(pageContent)) {" +
                            "                response.error_message = 'Your Account is Locked';" +
                            "                response.error_code = 3;" +
                            "            } else if(maxFailAttemptsRegex.test(pageContent)) {" +
                            "                response.error_message = 'Maximum login attempts reached, open VTOP in your browser to reset your password';" +
                            "                response.error_code = 4;" +
                            "            } else {" +
                            "                response.error_message = 'Unknown error';" +
                            "                response.error_code = 5;" +
                            "            }" +
                            "        }" +
                            "    }" +
                            "});" +
                            "return response;" +
                            "})();", responseString -> {
                        try {
                            JSONObject response = new JSONObject(responseString);
                            boolean isAuthorised = response.getBoolean("authorised");

                            if (isAuthorised) {
                                this.reloadPage("/content", false);
                            } else {
                                String errorMessage = response.getString("error_message");
                                Toast.makeText(getApplicationContext(), errorMessage, Toast.LENGTH_SHORT).show();

                                int errorCode = response.getInt("error_code");
                                if (errorCode == 1) {
                                    this.reloadPage("/login", false);
                                } else {
                                    if (errorCode == 2) {
                                        try {
                                            this.callback.onForceSignOut();
                                        } catch (Exception ignored) {}
                                    }

                                    this.endService(true);
                                }
                            }
                        } catch (Exception e) {
                            error(106, e.getLocalizedMessage());
                        }
                    });
                });
    }

    /**
     * Function to get a list of the semesters. These semesters are obtained from the Timetable page.
     */
    private void getSemesters() {
        /*
         *  JSON response format
         *
         *  {
         *      "semesters": [
         *          {
         *              "name": "Fall Semester 2020-21",
         *              "id": "CH2020211"
         *          },
         *          {
         *              "name": "Winter Semester 2020-21",
         *              "id": "CH2020215"
         *          },
         *          ...
         *      ]
         *  }
         */
        webView.evaluateJavascript("(function() {" +
                "var auth = $('#authorizedIDX').val();" +
                "var csrf = $('input[name=\"_csrf\"]').val();" +
                "function postSync(url, data) {" +
                "    var parts = [];" +
                "    for (var k in data) { if (Object.prototype.hasOwnProperty.call(data, k)) parts.push(encodeURIComponent(k) + '=' + encodeURIComponent(data[k])); }" +
                "    var xhr = new XMLHttpRequest();" +
                "    xhr.open('POST', url, false);" +
                "    xhr.setRequestHeader('Content-Type', 'application/x-www-form-urlencoded; charset=UTF-8');" +
                "    xhr.send(parts.join('&'));" +
                "    return xhr.responseText || '';" +
                "}" +
                "function parseDoc(html) { return new DOMParser().parseFromString(html, 'text/html'); }" +
                "var response = {};" +
                "var ttHtml = postSync('academics/common/StudentTimeTableChn', { verifyMenu: 'true', authorizedID: auth, _csrf: csrf, nocache: String(new Date().getTime()) });" +
                "if (ttHtml.toLowerCase().includes('not authorized')) {" +
                "    response.error_code = 1;" +
                "    response.error_message = 'Unauthorised user agent';" +
                "    return response;" +
                "}" +
                "if (!ttHtml.toLowerCase().includes('time table')) { return response; }" +
                "var ttDoc = parseDoc(ttHtml);" +
                "var ttSelect = ttDoc.getElementById('semesterSubId');" +
                "var byId = {};" +
                "var ttIds = [];" +
                "var minYear = Infinity;" +
                "if (ttSelect) {" +
                "    var ttOptions = ttSelect.getElementsByTagName('option');" +
                "    for (var i = 0; i < ttOptions.length; ++i) {" +
                "        if (!ttOptions[i].value) continue;" +
                "        var ttName = (ttOptions[i].innerText || ttOptions[i].textContent || '').replace(/\\s+/g, ' ').trim();" +
                "        byId[ttOptions[i].value] = { name: ttName, id: ttOptions[i].value };" +
                "        ttIds.push(ttOptions[i].value);" +
                "        var ym = ttName.match(/(\\d{4})-\\d{2}/);" +
                "        if (ym) minYear = Math.min(minYear, parseInt(ym[1], 10));" +
                "    }" +
                "}" +
                "response.semesters = ttIds.map(function(id) { return byId[id]; });" +
                // VTOP's timetable dropdown sometimes omits a semester that does
                // have timetable data (observed: current Fall missing, so it could
                // never be selected/synced). Supplement from the grade-view
                // dropdown: plain Fall/Winter/Summer semesters from the student's
                // earliest timetable year that are missing above, verified by
                // probing processViewTimeTable for actual timetable data.
                "try {" +
                "    if (ttIds.length) {" +
                "        var gvHtml = postSync('examinations/examGradeView/StudentGradeView', { verifyMenu: 'true', authorizedID: auth, _csrf: csrf, nocache: String(new Date().getTime()) });" +
                "        var gvDoc = parseDoc(gvHtml);" +
                "        var gvSelect = gvDoc.getElementById('semesterSubId');" +
                "        if (gvSelect) {" +
                "            var plain = /^(Fall|Winter|Summer) Semester \\d{4}-\\d{2}$/;" +
                "            var extras = {};" +
                "            var gvOptions = gvSelect.getElementsByTagName('option');" +
                "            for (var j = 0; j < gvOptions.length; ++j) {" +
                "                var gvId = gvOptions[j].value;" +
                "                if (!gvId || byId[gvId]) continue;" +
                "                var gvName = (gvOptions[j].innerText || gvOptions[j].textContent || '').replace(/\\s+/g, ' ').trim();" +
                "                if (!plain.test(gvName)) continue;" +
                "                var gym = gvName.match(/(\\d{4})-\\d{2}/);" +
                "                if (gym && parseInt(gym[1], 10) < minYear) continue;" +
                "                var probeDoc = parseDoc(postSync('processViewTimeTable', { _csrf: csrf, semesterSubId: gvId, authorizedID: auth }));" +
                "                if (probeDoc.getElementById('studentDetailsList')) extras[gvId] = { name: gvName, id: gvId };" +
                "            }" +
                "            if (Object.keys(extras).length) {" +
                "                var merged = [];" +
                "                var seen = {};" +
                "                for (var m = 0; m < gvOptions.length; ++m) {" +
                "                    var mid = gvOptions[m].value;" +
                "                    if ((byId[mid] || extras[mid]) && !seen[mid]) { merged.push(byId[mid] || extras[mid]); seen[mid] = 1; }" +
                "                }" +
                "                for (var n = 0; n < ttIds.length; ++n) { if (!seen[ttIds[n]]) merged.push(byId[ttIds[n]]); }" +
                "                response.semesters = merged;" +
                "            }" +
                "        }" +
                "    }" +
                "} catch (e) { }" +
                "return response;" +
                "})();", responseString -> {
            try {
                JSONObject response = new JSONObject(responseString);

                if (response.has("error_code")) {
                    if (response.getInt("error_code") == 1) {
                        Toast.makeText(getApplicationContext(), "Error " + 107 + ". Unauthorised user agent, attempting to update. Report a bug if this issue prevails.", Toast.LENGTH_SHORT).show();
                        updateUserAgent();
                        return;
                    }
                }

                JSONArray semesterArray = response.getJSONArray("semesters");
                this.semesters = new LinkedHashMap<>();

                for (int i = 0; i < semesterArray.length(); ++i) {
                    JSONObject semesterObject = semesterArray.getJSONObject(i);
                    this.semesters.put(semesterObject.getString("name"), semesterObject.getString("id"));
                }

                if (this.semesters.isEmpty()) {
                    if (resumeAfterFailedSemesterRefresh()) return;
                    error(201, "No semesters are available.");
                    return;
                }

                String[] semesterNames = this.semesters.keySet().toArray(new String[0]);
                this.callback.onRequestSemester(semesterNames);
            } catch (Exception e) {
                if (resumeAfterFailedSemesterRefresh()) return;
                error(201, e.getLocalizedMessage());
            }
        });
    }

    /**
     * Function to set the semester ID based on the semester selected.
     */
    public void setSemester(String semester) {
        this.semesterID = this.semesters.get(semester);
        if (this.semesterRefreshResumePending) {
            // Semester list refreshed for an on-demand scrape: resume the
            // pending scrape instead of starting the global-sync chain.
            this.semesterRefreshResumePending = false;
            resumePendingScrape();
            return;
        }
        if (fastSyncMode) {
            continueFastSync();
        } else {
            getName();
        }
    }

    private void resumePendingScrape() {
        if (this.academicCalendarMode) {
            startAcademicCalendarDom();
        } else if (this.gradeHistoryMode) {
            scrapeGradeHistory();
        }
    }

    /**
     * Best-effort semester refresh for on-demand scrapes: if refreshing the
     * list fails, resume the pending scrape against the stale list instead
     * of aborting it with error 201. Returns false when no scrape is pending
     * (global/Fast Sync keep their existing error handling).
     */
    private boolean resumeAfterFailedSemesterRefresh() {
        if (!this.semesterRefreshResumePending) return false;
        this.semesterRefreshResumePending = false;
        android.util.Log.d("VTOPService", "semester refresh failed; resuming pending scrape with stale semester list");
        resumePendingScrape();
        return true;
    }

    // ---------- Fast Sync (per-item sync; global sync path below is untouched) ----------

    private boolean wants(String item) {
        return fastSyncMode && fastSyncItems.contains(item);
    }

    private void expandFastSyncDependencies() {
        // Silent auto-bundles: prerequisites each stage truly needs in memory/DB.
        if (wants(SYNC_ATTENDANCE) || wants(SYNC_MARKS) || wants(SYNC_PERFORMANCE)
                || wants(SYNC_EXAMS) || wants(SYNC_TIMETABLE) || wants(SYNC_OTHER)) {
            fastSyncItems.add(SYNC_COURSES); // slot -> courseId maps are built by downloadCourses()
            // SYNC_EXAMS also needs it: downloadExamSchedule() resolves slot -> courseId
            // via getCourseId(), which dereferences theorySlots (null until courses run).
        }
        if (wants(SYNC_PERFORMANCE)) {
            fastSyncItems.add(SYNC_MARKS); // cumulative marks are built by downloadMarks()
        }
        if (wants(SYNC_JOURNEY)) {
            fastSyncItems.add(SYNC_BASIC);          // CGPA / credits / curriculum scrape
            fastSyncItems.add(SYNC_GRADE_HISTORY);  // semester GPAs & grade distribution
        }
        if (wants(SYNC_BASIC_MORE)) {
            // Combined row: basic profile data + everything global sync collects
            // that has no dedicated fast-sync row (timetable/staff).
            fastSyncItems.add(SYNC_BASIC);
            fastSyncItems.add(SYNC_OTHER);
            fastSyncItems.add(SYNC_COURSES);
        }
        if (wants(SYNC_OTHER)) {
            fastSyncItems.add(SYNC_TIMETABLE);
            fastSyncItems.add(SYNC_STAFF);

        }
        if (wants(SYNC_COURSES)) {
            // downloadCourses() replaces courses/slots wholesale, and the
            // child tables reference them with ON DELETE CASCADE (attendance,
            // exams, timetable via slots) or SET NULL (marks.course_id).
            // Without re-running those stages, a per-item fast sync silently
            // wipes them (e.g. Attendance sync used to empty the timetable).
            fastSyncItems.add(SYNC_TIMETABLE);
            fastSyncItems.add(SYNC_ATTENDANCE);
            fastSyncItems.add(SYNC_EXAMS);
            fastSyncItems.add(SYNC_MARKS);
        }
    }

    private void continueFastSync() {
        if (!fastSyncMode) return;
        android.util.Log.d("VTOPService", "continueFastSync done=" + fastSyncDone + " items=" + fastSyncItems);
        if (wants(SYNC_BASIC) && !fastSyncDone.contains(SYNC_BASIC)) { getName(); return; }
        if (wants(SYNC_COURSES) && !fastSyncDone.contains(SYNC_COURSES)) { downloadCourses(); return; }
        if (wants(SYNC_ATTENDANCE) && !fastSyncDone.contains(SYNC_ATTENDANCE)) { downloadAttendance(); return; }
        if (wants(SYNC_MARKS) && !fastSyncDone.contains(SYNC_MARKS)) { downloadMarks(); return; }
        if (wants(SYNC_PERFORMANCE) && !fastSyncDone.contains(SYNC_PERFORMANCE)) { downloadGrades(); return; }
        if (wants(SYNC_EXAMS) && !fastSyncDone.contains(SYNC_EXAMS)) { downloadExamSchedule(); return; }
        if (wants(SYNC_TIMETABLE) && !fastSyncDone.contains(SYNC_TIMETABLE)) { downloadTimetable(); return; }
        if (wants(SYNC_STAFF) && !fastSyncDone.contains(SYNC_STAFF)) { downloadProctor(); return; }
        if (wants(SYNC_GRADE_HISTORY) && !fastSyncDone.contains(SYNC_GRADE_HISTORY)) { downloadGradeHistory(); return; }
        if (wants(SYNC_ACADEMIC_CALENDAR) && !fastSyncDone.contains(SYNC_ACADEMIC_CALENDAR)) {
            this.academicCalendarFromFastSync = true;
            startAcademicCalendarDom();
            return;
        }
        finishFastSync();
    }

    private void stageDone(String stage) {
        fastSyncDone.add(stage);
        this.fastSyncErrorRetries = 0;
        android.util.Log.d("VTOPService", "stageDone " + stage);
    }

    /** Short buzz confirming a sync finished (global, Fast Sync, and on-demand scrapes). */
    private void vibrateSyncComplete() {
        try {
            Vibrator vibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            if (vibrator != null && vibrator.hasVibrator()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createOneShot(200, VibrationEffect.DEFAULT_AMPLITUDE));
                } else {
                    vibrator.vibrate(200);
                }
            }
        } catch (Exception ignored) {
        }
    }

    private void finishFastSync() {
        vibrateSyncComplete();
        this.notification.setContentTitle(getString(R.string.completing_sync));
        this.notification.setProgress(0, 0, true);
        this.notification.setContentText(null);
        this.notificationManager.notify(SettingsRepository.NOTIFICATION_ID_VTOP_DOWNLOAD, this.notification.build());
        try {
            if (this.callback != null) this.callback.onComplete();
        } catch (Exception ignored) {
        }
        this.endService(true);
    }

    // ---------- Academic Journey scrape (from StudentGradeHistory page) ----------

    private static Double parseJourneyDouble(String value) {
        if (value == null) return null;
        String cleaned = value.replace("*", "").replace(",", "").trim();
        try {
            double parsed = Double.parseDouble(cleaned);
            return Double.isNaN(parsed) ? null : parsed;
        } catch (Exception e) {
            return null;
        }
    }

    private void saveAcademicJourney(JSONObject response) {
        try {
            JSONArray sections = response.optJSONArray("journeySections");
            if (sections == null) return;

            JSONArray curriculum = new JSONArray();
            JSONArray basket = new JSONArray();

            for (int i = 0; i < sections.length(); ++i) {
                JSONObject section = sections.optJSONObject(i);
                if (section == null) continue;
                String caption = section.optString("caption", "").toLowerCase(java.util.Locale.ROOT);
                JSONArray rows = section.optJSONArray("rows");
                if (rows == null) continue;
                String firstRowText = "";
                if (rows.length() > 0 && rows.optJSONArray(0) != null) {
                    for (int c = 0; c < rows.optJSONArray(0).length(); ++c) firstRowText += " " + rows.optJSONArray(0).optString(c, "");
                }
                boolean isBasket = caption.contains("basket") || firstRowText.toLowerCase(java.util.Locale.ROOT).contains("basket");
                JSONArray target = isBasket ? basket : curriculum;

                int earnedIdx = -1, progressIdx = -1, requiredIdx = -1, nameIdx = 0;
                for (int r = 0; r < rows.length(); ++r) {
                    JSONArray row = rows.optJSONArray(r);
                    if (row == null) continue;
                    boolean isHeader = false;
                    for (int c = 0; c < row.length(); ++c) {
                        String cell = row.optString(c, "").toLowerCase(java.util.Locale.ROOT);
                        if (cell.contains("earned")) { earnedIdx = c; isHeader = true; }
                        else if (cell.contains("progress") || cell.contains("pursuing") || cell.contains("inprogress")) { progressIdx = c; isHeader = true; }
                        else if (cell.contains("required")) { requiredIdx = c; isHeader = true; }
                    }
                    if (isHeader) continue;
                    if (earnedIdx < 0 || requiredIdx < 0) {
                        // Fallback layout: Name | Earned | In Progress | Required
                        if (row.length() < 4) continue;
                        earnedIdx = 1; progressIdx = 2; requiredIdx = 3;
                    }
                    if (requiredIdx >= row.length() || earnedIdx >= row.length()) continue;
                    String name = row.optString(nameIdx, "").trim();
                    Double earned = parseJourneyDouble(row.optString(earnedIdx, ""));
                    Double required = parseJourneyDouble(row.optString(requiredIdx, ""));
                    if (name.isEmpty() || earned == null || required == null) continue;
                    // Drop misparsed summary rows (e.g. the credits/CGPA row whose
                    // first cell is "102.0") and 0/0 rows such as Bridge Course.
                    if (name.matches("-?[\\d.,]+")) continue;
                    if (required <= 0 && earned <= 0) continue;
                    String lowerName = name.toLowerCase(java.util.Locale.ROOT);
                    if (lowerName.contains("total") || lowerName.equals("earned")) continue;
                    Double progress = progressIdx >= 0 && progressIdx < row.length()
                            ? parseJourneyDouble(row.optString(progressIdx, "")) : null;
                    JSONObject item = new JSONObject();
                    item.put("name", name);
                    item.put("earned", earned);
                    item.put("inProgress", progress == null ? 0 : progress);
                    item.put("required", required);
                    target.put(item);
                }
            }

            if (curriculum.length() == 0 && basket.length() == 0) return;
            // Overall degree totals (as shown by VTOP / reference apps) count only
            // graded curriculum categories: *-marked / non-graded categories and
            // basket credits are excluded. E.g. required 162-11=151, earned 102-9=93.
            double totalRequired = 0, countedEarned = 0;
            for (int i = 0; i < curriculum.length(); ++i) {
                JSONObject cat = curriculum.optJSONObject(i);
                if (cat == null) continue;
                String name = cat.optString("name", "").toLowerCase(java.util.Locale.ROOT);
                if (name.contains("*") || name.contains("non-graded") || name.contains("non graded")) continue;
                totalRequired += cat.optDouble("required", 0);
                countedEarned += cat.optDouble("earned", 0);
            }

            JSONObject journey = new JSONObject();
            journey.put("curriculum", curriculum);
            journey.put("basket", basket);
            journey.put("totalRequired", totalRequired);
            journey.put("countedEarned", countedEarned);
            journey.put("syncedAt", Calendar.getInstance().getTimeInMillis());
            sharedPreferences.edit().putString("academicJourneyData", journey.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    /**
     * Function to save the name of the user in SharedPreferences.
     */
    private void getName() {
        updateProgress(R.string.downloading_profile);

        /*
         *  JSON response format
         *
         *  {
         *      "name": "JOHN DOE"
         *  }
         */
        webView.evaluateJavascript("(function() {" +
                "var data = 'verifyMenu=true&authorizedID=' + $('#authorizedIDX').val() + '&_csrf=' + $('input[name=\"_csrf\"]').val() + '&nocache=@(new Date().getTime())';" +
                "var response = {};" +
                "$.ajax({" +
                "    type: 'POST'," +
                "    url : 'studentsRecord/StudentProfileAllView'," +
                "    data : data," +
                "    async: false," +
                "    success: function(res) {" +
                "        if(res.toLowerCase().includes('personal information')) {" +
                "            var doc = new DOMParser().parseFromString(res, 'text/html');" +
                "            var cells = doc.getElementsByTagName('td');" +
                "            for(var i = 0; i < cells.length; ++i) {" +
                "                var key = cells[i].innerText.toLowerCase();" +
                "                if(key.includes('student') && key.includes('name')) {" +
                "                    response.name = cells[++i].innerHTML;" +
                "                    break;" +
                "                }" +
                "            }" +
                "        }" +
                "    }" +
                "});" +
                "return response;" +
                "})();", responseString -> {
            try {
                JSONObject response = new JSONObject(responseString);
                sharedPreferences.edit().putString("name", response.getString("name")).apply();

                this.getCreditsCGPA();
            } catch (Exception e) {
                error(301, e.getLocalizedMessage());
            }
        });
    }

    /**
     * Function to sve the earned credits and CGPA in SharedPreferences.
     */
    private void getCreditsCGPA() {
        this.updateProgress(null);

        /*
         *  JSON response format
         *
         *  {
         *      "cgpa": 8.58
         *      "total_credits": 64
         *  }
         */
        webView.evaluateJavascript("(function() {" +
                "var data = 'verifyMenu=true&authorizedID=' + $('#authorizedIDX').val() + '&_csrf=' + $('input[name=\"_csrf\"]').val() + '&nocache=@(new Date().getTime())';" +
                "var response = {};" +
                "$.ajax({" +
                "    type: 'POST'," +
                "    url : 'examinations/examGradeView/StudentGradeHistory'," +
                "    data : data," +
                "    async: false," +
                "    success: function(res) {" +
                "        var doc = new DOMParser().parseFromString(res, 'text/html');" +
                "        var tables = doc.getElementsByTagName('table');" +
                "        for (var i = tables.length - 1; i >= 0 ; --i) {" +
                "            var headings = tables[i].getElementsByTagName('tr')[0].getElementsByTagName('td');" +
                "            if (headings[0].innerText.toLowerCase().includes('credits')) {" +
                "                var creditsIndex, cgpaIndex;" +
                "                for (var j = 0; j < headings.length; ++j) {" +
                "                    var heading = headings[j].innerText.toLowerCase();" +
                "                    if (heading.includes('earned')) {" +
                "                        creditsIndex = j + headings.length;" +
                "                    } else if (heading.includes('cgpa')) {" +
                "                        cgpaIndex = j + headings.length;" +
                "                    }" +
                "                }" +
                "                var cells = tables[i].getElementsByTagName('td');" +
                "                response.cgpa = parseFloat(cells[cgpaIndex].innerText) || 0;" +
                "                response.total_credits = parseFloat(cells[creditsIndex].innerText) || 0;" +
                "                break;" +
                "            }" +
                "        }" +
                "        response.journeySections = [];" +
                // Academic Journey sections are only scraped for the Fast Sync
                // Academic Journey row — never during global sync (slow, and
                // the resulting data is only needed by the Journey page).
                "        if (" + (this.fastSyncMode && wants(SYNC_JOURNEY)) + ") {" +
                "        for (var ti = 0; ti < tables.length; ++ti) {" +
                "            var t = tables[ti];" +
                "            var trows = t.getElementsByTagName('tr');" +
                "            if (!trows || trows.length < 2) continue;" +
                "            var caption = '';" +
                "            var prev = t.previousElementSibling; var hops = 0;" +
                "            while (prev && hops < 5 && !caption) { var pt = (prev.innerText || prev.textContent || '').replace(/\\s+/g, ' ').trim(); if (pt && pt.length < 160) caption = pt; prev = prev.previousElementSibling; hops++; }" +
                "            var section = { caption: caption, rows: [] };" +
                "            for (var ri = 0; ri < trows.length && ri < 80; ++ri) {" +
                "                var rcells = trows[ri].getElementsByTagName('td');" +
                "                if (!rcells || rcells.length === 0) rcells = trows[ri].getElementsByTagName('th');" +
                "                var row = [];" +
                "                for (var ci = 0; ci < rcells.length; ++ci) row.push((rcells[ci].innerText || rcells[ci].textContent || '').replace(/\\s+/g, ' ').trim());" +
                "                if (row.length) section.rows.push(row);" +
                "            }" +
                "            if (section.rows.length) response.journeySections.push(section);" +
                "        }" +
                "        }" +
                "    }" +
                "});" +
                "return response;" +
                "})();", responseString -> {
            try {
                JSONObject response = new JSONObject(responseString);
                this.sharedPreferences.edit().putFloat("cgpa", (float) response.getDouble("cgpa")).apply();
                this.sharedPreferences.edit().putFloat("totalCredits", (float) response.getDouble("total_credits")).apply();
                // No-op unless the JS above included journey sections
                // (Fast Sync Academic Journey only).
                saveAcademicJourney(response);

                if (fastSyncMode) {
                    stageDone(SYNC_BASIC);
                    continueFastSync();
                } else {
                    this.downloadCourses();
                }
            } catch (Exception e) {
                error(302, e.getLocalizedMessage());
            }
        });
    }

    /**
     * Function to download the course info from the timetable page.
     */
    private void downloadCourses() {
        this.updateProgress(R.string.downloading_courses);

        /*
         *  JSON response format
         *
         *  {
         *      "courses": [
         *          {
         *              "code": "CSE1001",
         *              "title": "Problem Solving and Programming",
         *              "type": "lab"|"project"|"theory",
         *              "credits": 3,
         *              "slots": [
         *                  "L45",
         *                  "L46"
         *              ],
         *              "venue": "AB2 - 015",
         *              "faculty": "JOHN DOE"
         *          },
         *          ...
         *      ]
         *  }
         */
        webView.evaluateJavascript("(function() {" +
                "var data = '_csrf=' + $('input[name=\"_csrf\"]').val() + '&semesterSubId=' + '" + semesterID + "' + '&authorizedID=' + $('#authorizedIDX').val();" +
                "var response = {" +
                "    courses: []" +
                "};" +
                "$.ajax({" +
                "    type : 'POST'," +
                "    url : 'processViewTimeTable'," +
                "    data : data," +
                "    async: false," +
                "    success : function(res) {" +
                "        var doc = new DOMParser().parseFromString(res, 'text/html');" +
                "        if (!doc.getElementById('studentDetailsList')) {" +
                "            return;" +
                "        }" +
                "        var table = doc.getElementById('studentDetailsList').getElementsByTagName('table')[0];" +
                "        var headings = table.getElementsByTagName('th');" +
                "        var courseIndex, creditsIndex, slotVenueIndex, facultyIndex;" +
                "        for(var i = 0; i < headings.length; ++i) {" +
                "            var heading = headings[i].innerText.toLowerCase();" +
                "            if (heading == 'course') {" +
                "                courseIndex = i;" +
                "            } else if (heading == 'l t p j c') {" +
                "                creditsIndex = i;" +
                "            } else if (heading.includes('slot')) {" +
                "                slotVenueIndex = i;" +
                "            } else if (heading.includes('faculty')) {" +
                "                facultyIndex = i;" +
                "            }" +
                "        }" +
                "        var cells = table.getElementsByTagName('td');" +
                "        var headingOffset = headings[0].innerText.toLowerCase().includes('invoice') ? -1 : 0;" +
                "        var cellOffset = cells[0].innerText.toLowerCase().includes('invoice') ? 1 : 0;" +
                "        var offset = headingOffset + cellOffset;" +
                "        while (courseIndex < cells.length && creditsIndex < cells.length && slotVenueIndex < cells.length && facultyIndex < cells.length) {" +
                "            var course = {};" +
                "            var rawCourse = cells[courseIndex + offset].innerText.replace(/\\t/g,'').replace(/\\n/g,' ');" +
                "            var rawCourseType = rawCourse.split('(').slice(-1)[0].toLowerCase();" +
                "            var rawCredits = cells[creditsIndex + offset].innerText.replace(/\\t/g,'').replace(/\\n/g,' ').trim().split(' ');" +
                "            var rawSlotVenue = cells[slotVenueIndex + offset].innerText.replace(/\\t/g,'').replace(/\\n/g,'').split('-');" +
                "            var rawFaculty = cells[facultyIndex + offset].innerText.replace(/\\t/g,'').replace(/\\n/g,'').split('-');" +
                "            var codeMatch = rawCourse.match(/[A-Z]{3,5}[0-9]{3,4}[A-Z]?/);" +
                "            course.code = codeMatch ? codeMatch[0] : rawCourse.split('-')[0].trim();" +
                "            course.title = rawCourse.split('-').slice(1).join('-').split('(')[0].trim();" +
                "            course.type = (rawCourseType.includes('lab')) ? 'lab' : ((rawCourseType.includes('project')) ? 'project' : 'theory');" +
                "            course.credits = parseInt(rawCredits[rawCredits.length - 1]) || 0;" +
                "            course.slots = rawSlotVenue[0].trim().split('+');" +
                "            course.venue = rawSlotVenue.slice(1, rawSlotVenue.length).join(' - ').trim();" +
                "            course.faculty = rawFaculty[0].trim();" +
                "            response.courses.push(course);" +
                "            courseIndex += headings.length + headingOffset;" +
                "            creditsIndex += headings.length + headingOffset;" +
                "            slotVenueIndex += headings.length + headingOffset;" +
                "            facultyIndex += headings.length + headingOffset;" +
                "        }" +
                "    }" +
                "});" +
                "return response;" +
                "})();", responseString -> {
            try {
                JSONObject response = new JSONObject(responseString);
                JSONArray courseArray = response.getJSONArray("courses");

                List<Course> courses = new ArrayList<>();
                List<Slot> slots = new ArrayList<>();

                this.theorySlots = new HashMap<>();
                this.labSlots = new HashMap<>();
                this.projectSlots = new HashMap<>();

                this.theoryCourses = new HashMap<>();
                this.labCourses = new HashMap<>();
                this.projectCourses = new HashMap<>();

                for (int i = 0, slotId = 1; i < courseArray.length(); ++i) {
                    JSONObject courseObject = courseArray.getJSONObject(i);
                    Course course = new Course();

                    course.id = i + 1;
                    course.code = this.getStringValue(courseObject, "code");
                    course.title = this.getStringValue(courseObject, "title");
                    course.type = this.getStringValue(courseObject, "type");
                    course.credits = this.getIntegerValue(courseObject, "credits");
                    course.venue = this.getStringValue(courseObject, "venue");
                    course.faculty = this.getStringValue(courseObject, "faculty");

                    courses.add(course);

                    Map<String, Slot> slotReference;

                    if (course.type.equals("lab")) {
                        slotReference = this.labSlots;
                        this.labCourses.put(course.id, course);
                    } else if (course.type.equals("project")) {
                        slotReference = this.projectSlots;
                        this.projectCourses.put(course.id, course);
                    } else {
                        slotReference = this.theorySlots;
                        this.theoryCourses.put(course.id, course);
                    }

                    JSONArray slotsArray = courseObject.getJSONArray("slots");
                    for (int j = 0; j < slotsArray.length(); ++j, ++slotId) {
                        Slot slot = new Slot();

                        slot.id = slotId;
                        slot.slot = slotsArray.getString(j);
                        slot.courseId = course.id;

                        slots.add(slot);
                        slotReference.put(slot.slot, slot);
                    }
                }

                CoursesDao coursesDao = this.appDatabase.coursesDao();

                Observable<Object> deleteAllObservable = Observable.fromCompletable(coursesDao.deleteAll());
                Observable<Object> insertCoursesObservable = Observable.fromCompletable(coursesDao.insertCourses(courses));
                Observable<Object> insertSlotsObservable = Observable.fromCompletable(coursesDao.insertSlots(slots));

                Observable
                        .concat(
                                deleteAllObservable,
                                insertCoursesObservable,
                                insertSlotsObservable
                        )
                        .subscribeOn(Schedulers.single())
                        .observeOn(AndroidSchedulers.mainThread())
                        .subscribe(new Observer<Object>() {
                            @Override
                            public void onSubscribe(@NonNull Disposable d) {
                            }

                            @Override
                            public void onNext(@NonNull Object o) {
                            }

                            @Override
                            public void onError(@NonNull Throwable e) {
                                error(402, e.getLocalizedMessage());
                            }

                            @Override
                            public void onComplete() {
                                if (fastSyncMode) {
                                    stageDone(SYNC_COURSES);
                                    continueFastSync();
                                } else {
                                    downloadTimetable();
                                }
                            }
                        });
            } catch (Exception e) {
                error(401, e.getLocalizedMessage());
            }
        });
    }

    /**
     * Function to download the timetable.
     */
    private void downloadTimetable() {
        updateProgress(R.string.downloading_timetable);

        /*
         *  JSON response format
         *
         *  {
         *      "lab": [
         *          {
         *              "start_time": "08:00",
         *              "end_time": "08:50",
         *              "sunday": null,
         *              "monday": null",
         *              "tuesday": null,
         *              "wednesday": null,
         *              "thursday": null,
         *              "friday": null,
         *              "saturday": null,
         *          },
         *          ...
         *      ],
         *      "theory": [
         *          {
         *              "start_time": "08:00",
         *              "end_time": "08:50",
         *              "sunday": null,
         *              "monday": "A1",
         *              "tuesday": "B1",
         *              "wednesday": null,
         *              "thursday": "D1",
         *              "friday": "E1",
         *              "saturday": "F1",
         *          },
         *          ...
         *      ]
         *  }
         */
        webView.evaluateJavascript("(function() {" +
                "var data = '_csrf=' + $('input[name=\"_csrf\"]').val() + '&semesterSubId=' + '" + semesterID + "' + '&authorizedID=' + $('#authorizedIDX').val();" +
                "var response = {" +
                "    lab: []," +
                "    theory: []" +
                "};" +
                "$.ajax({" +
                "    type : 'POST'," +
                "    url : 'processViewTimeTable'," +
                "    data : data," +
                "    async: false," +
                "    success : function(res) {" +
                "        var doc = new DOMParser().parseFromString(res, 'text/html');" +
                "        var table = doc.getElementById('timeTableStyle');" +
                "        if (!table || !doc.getElementById('studentDetailsList')) {" +
                "            return;" +
                "        }" +
                // Flat cell-stream parse (the pre-rewrite upstream logic): VTOP's
                // timetable cells don't place day/type labels in fixed columns,
                // so match them by substring anywhere in the cell stream instead
                // of assuming a row layout (the row-based rewrite matched no
                // day/type cells on the real page and left every weekday null).
                "        var cells = table.getElementsByTagName('td');" +
                "        var key, type;" +
                "        for (var i = 0, j = 0; i < cells.length; ++i) {" +
                "            var content = cells[i].innerText.toUpperCase();" +
                "            if (content.includes('THEORY')) {" +
                "                type = 'theory';" +
                "                j = 0;" +
                "                continue;" +
                "            } else if (content.includes('LAB')) {" +
                "                type = 'lab';" +
                "                j = 0;" +
                "                continue;" +
                "            } else if (content.includes('START')) {" +
                "                key = 'start';" +
                "                continue;" +
                "            } else if (content.includes('END')) {" +
                "                key = 'end';" +
                "                continue;" +
                "            } else if (content.includes('SUN')) {" +
                "                key = 'sunday';" +
                "                continue;" +
                "            } else if (content.includes('MON')) {" +
                "                key = 'monday';" +
                "                continue;" +
                "            } else if (content.includes('TUE')) {" +
                "                key = 'tuesday';" +
                "                continue;" +
                "            } else if (content.includes('WED')) {" +
                "                key = 'wednesday';" +
                "                continue;" +
                "            } else if (content.includes('THU')) {" +
                "                key = 'thursday';" +
                "                continue;" +
                "            } else if (content.includes('FRI')) {" +
                "                key = 'friday';" +
                "                continue;" +
                "            } else if (content.includes('SAT')) {" +
                "                key = 'saturday';" +
                "                continue;" +
                "            } else if (content.includes('LUNCH')) {" +
                "                continue;" +
                "            }" +
                "            if (key == 'start') {" +
                "                response[type].push({ start_time: content.trim() });" +
                "            } else if (key == 'end') {" +
                "                response[type][j++].end_time = content.trim();" +
                "            } else if (content.split('-').length > 1) {" +
                "                response[type][j++][key] = content.split('-')[0].trim();" +
                "            } else {" +
                "                response[type][j++][key] = null;" +
                "            }" +
                "        }" +
                "    }" +
                "});" +
                "return response;" +
                "})();", responseString -> {
            try {
                JSONObject response = new JSONObject(responseString);
                JSONArray labArray = response.getJSONArray("lab");
                JSONArray theoryArray = response.getJSONArray("theory");

                SettingsRepository.clearNotificationPendingIntents(this.getApplicationContext());

                List<Timetable> timetable = new ArrayList<>();

                /*
                    Used for converting 12-hour to 24-hour if necessary
                 */
                SimpleDateFormat hour24 = new SimpleDateFormat("HH:mm", Locale.ENGLISH);
                SimpleDateFormat hour12 = new SimpleDateFormat("h:mm a", Locale.ENGLISH);

                for (int i = 0; i < labArray.length() && i < theoryArray.length(); ++i) {
                    JSONObject labObject = labArray.getJSONObject(i);
                    JSONObject theoryObject = theoryArray.getJSONObject(i);

                    Timetable lab = new Timetable();
                    Timetable theory = new Timetable();

                    lab.id = i * 2 + 1;
                    lab.startTime = this.getStringValue(labObject, "start_time");
                    lab.endTime = this.getStringValue(labObject, "end_time");
                    lab.sunday = this.getSlotId(this.getStringValue(labObject, "sunday"), Course.TYPE_LAB);
                    lab.monday = this.getSlotId(this.getStringValue(labObject, "monday"), Course.TYPE_LAB);
                    lab.tuesday = this.getSlotId(this.getStringValue(labObject, "tuesday"), Course.TYPE_LAB);
                    lab.wednesday = this.getSlotId(this.getStringValue(labObject, "wednesday"), Course.TYPE_LAB);
                    lab.thursday = this.getSlotId(this.getStringValue(labObject, "thursday"), Course.TYPE_LAB);
                    lab.friday = this.getSlotId(this.getStringValue(labObject, "friday"), Course.TYPE_LAB);
                    lab.saturday = this.getSlotId(this.getStringValue(labObject, "saturday"), Course.TYPE_LAB);

                    theory.id = i * 2 + 2;
                    theory.startTime = this.getStringValue(theoryObject, "start_time");
                    theory.endTime = this.getStringValue(theoryObject, "end_time");
                    theory.sunday = this.getSlotId(this.getStringValue(theoryObject, "sunday"), Course.TYPE_THEORY);
                    theory.monday = this.getSlotId(this.getStringValue(theoryObject, "monday"), Course.TYPE_THEORY);
                    theory.tuesday = this.getSlotId(this.getStringValue(theoryObject, "tuesday"), Course.TYPE_THEORY);
                    theory.wednesday = this.getSlotId(this.getStringValue(theoryObject, "wednesday"), Course.TYPE_THEORY);
                    theory.thursday = this.getSlotId(this.getStringValue(theoryObject, "thursday"), Course.TYPE_THEORY);
                    theory.friday = this.getSlotId(this.getStringValue(theoryObject, "friday"), Course.TYPE_THEORY);
                    theory.saturday = this.getSlotId(this.getStringValue(theoryObject, "saturday"), Course.TYPE_THEORY);

                    /*
                        Formatting time in 24-hour in-case it's given in 12-hour format because VIT
                        thought it would be a good idea to use both 12-hour and 24-hour formats

                        This conversion works under the assumption that there will not be any classes
                        after 20:00 and before 08:00. If the time is less than 08:00, the time is in
                        a 12-hour format and has to be converted
                     */
                    String[] timings = {lab.startTime, lab.endTime, theory.startTime, theory.endTime};
                    for (int j = 0; j < timings.length; ++j) {
                        try {
                            Date time = hour24.parse(timings[j]);
                            Date hourStart = hour24.parse("08:00");

                            if (time != null && time.before(hourStart)) {
                                time = hour12.parse(timings[j] + " PM");
                                if (time != null) {
                                    timings[j] = hour24.format(time);
                                }
                            }
                        } catch (Exception ignored) {
                        }
                    }

                    lab.startTime = timings[0];
                    lab.endTime = timings[1];
                    theory.startTime = timings[2];
                    theory.endTime = timings[3];

                    timetable.add(lab);
                    timetable.add(theory);

                    try {
                        SettingsRepository.setTimetableNotifications(this.getApplicationContext(), lab);
                        SettingsRepository.setTimetableNotifications(this.getApplicationContext(), theory);
                    } catch (Exception ignored) {
                    }
                }

                TimetableDao timetableDao = appDatabase.timetableDao();

                Observable<Object> deleteAllObservable = Observable.fromCompletable(timetableDao.deleteAll());
                Observable<Object> insertTimetableObservable = Observable.fromCompletable(timetableDao.insert(timetable));

                Observable
                        .concat(
                                deleteAllObservable,
                                insertTimetableObservable
                        )
                        .subscribeOn(Schedulers.single())
                        .observeOn(AndroidSchedulers.mainThread())
                        .subscribe(new Observer<Object>() {
                            @Override
                            public void onSubscribe(@NonNull Disposable d) {
                            }

                            @Override
                            public void onNext(@NonNull Object o) {
                            }

                            @Override
                            public void onError(@NonNull Throwable e) {
                                error(502, e.getLocalizedMessage());
                            }

                            @Override
                            public void onComplete() {
                                if (fastSyncMode) {
                                    stageDone(SYNC_TIMETABLE);
                                    continueFastSync();
                                } else {
                                    downloadAttendance();
                                }
                            }
                        });
            } catch (Exception e) {
                error(501, e.getLocalizedMessage());
            }
        });
    }

    /**
     * Function to download the attendance.
     */
    private void downloadAttendance() {
        updateProgress(R.string.downloading_attendance);

        /*
         *  JSON response format
         *
         *  {
         *      "attendance": [
         *          {
         *              "slot": "L45",
         *              "course_type": "Lab Only",
         *              "attendance_type": "Regular",
         *              "attended": 81,
         *              "total": 83,
         *              "percentage": 98,
         *              "attendance_details": [
         *                  {
         *                      "class_date": "12-Dec-2026",
         *                      "day_time": "Monday",
         *                      "slot": "L45",
         *                      "attendance_type": "Regular",
         *                      "status": "Present",
         *                      "details": "12-Dec-2026 | Present"
         *                  }
         *              ]
         *          },
         *          ...
         *      ]
         *  }
         */
        webView.evaluateJavascript(this.loadAttendanceScrapeScript(), responseString -> {
            try {
                JSONObject response = new JSONObject(responseString);
                JSONArray attendanceArray = response.getJSONArray("attendance");
                if (attendanceArray.length() == 0) {
                    error(601, "No attendance rows were found in the VTOP response.");
                    return;
                }

                List<Attendance> attendance = new ArrayList<>();
                List<AttendanceDetail> attendanceDetails = new ArrayList<>();

                int attendedClasses = 0;
                int totalClasses = 0;

                for (int i = 0; i < attendanceArray.length(); ++i) {
                    JSONObject attendanceObject = attendanceArray.getJSONObject(i);
                    Attendance attendanceItem = new Attendance();

                    int courseType = Course.TYPE_THEORY;

                    if (attendanceObject.getString("course_type").toLowerCase().contains("lab")) {
                        courseType = Course.TYPE_LAB;
                    }

                    int attendanceId = i + 1;
                    attendanceItem.id = attendanceId;
                    attendanceItem.courseId = this.getCourseId(attendanceObject.getString("slot"), courseType);
                    attendanceItem.attended = this.getIntegerValue(attendanceObject, "attended");
                    attendanceItem.total = this.getIntegerValue(attendanceObject, "total");
                    attendanceItem.attendanceType = this.getStringValue(attendanceObject, "attendance_type");
                    attendanceItem.classNumber = this.getStringValue(attendanceObject, "class_number");

                    if (attendanceItem.attended != null && attendanceItem.total != null && attendanceItem.total != 0) {
                        attendanceItem.percentage = (int) Math.ceil((attendanceItem.attended * 100.0) / attendanceItem.total);
                        attendedClasses += attendanceItem.attended;
                        totalClasses += attendanceItem.total;
                    }

                    attendance.add(attendanceItem);

                    JSONArray attendanceDetailsArray = attendanceObject.optJSONArray("attendance_details");
                    if (attendanceDetailsArray != null) {
                        for (int j = 0; j < attendanceDetailsArray.length(); ++j) {
                            JSONObject attendanceDetailObject = attendanceDetailsArray.getJSONObject(j);
                            AttendanceDetail attendanceDetailItem = new AttendanceDetail();

                            attendanceDetailItem.attendanceId = attendanceId;
                            attendanceDetailItem.classDate = this.getStringValue(attendanceDetailObject, "class_date");
                            attendanceDetailItem.dayTime = this.getStringValue(attendanceDetailObject, "day_time");
                            attendanceDetailItem.slot = this.getStringValue(attendanceDetailObject, "slot");
                            attendanceDetailItem.attendanceType = this.getStringValue(attendanceDetailObject, "attendance_type");
                            attendanceDetailItem.status = this.getStringValue(attendanceDetailObject, "status");
                            attendanceDetailItem.details = this.getStringValue(attendanceDetailObject, "details");

                            if (attendanceDetailItem.attendanceType == null || attendanceDetailItem.attendanceType.isEmpty()) {
                                attendanceDetailItem.attendanceType = attendanceItem.attendanceType;
                            }

                            attendanceDetails.add(attendanceDetailItem);
                        }
                    }
                }

                int overallAttendance = 0;

                if (totalClasses != 0) {
                    overallAttendance = (attendedClasses * 100) / totalClasses;
                }

                sharedPreferences.edit()
                        .putInt("overallAttendance", overallAttendance)
                        .putInt("overallAttendanceAttended", attendedClasses)
                        .putInt("overallAttendanceTotal", totalClasses)
                        .apply();

                AttendanceDao attendanceDao = appDatabase.attendanceDao();
                Observable<Object> deleteObservable = Observable.fromCompletable(attendanceDao.delete());
                Observable<Object> insertObservable = Observable.fromCompletable(attendanceDao.insert(attendance));
                Observable<Object> insertDetailsObservable = attendanceDetails.isEmpty()
                        ? Observable.empty()
                        : Observable.fromCompletable(appDatabase.attendanceDetailDao().insert(attendanceDetails));

                Observable
                        .concat(deleteObservable, insertObservable, insertDetailsObservable)
                        .subscribeOn(Schedulers.single())
                        .observeOn(AndroidSchedulers.mainThread())
                        .subscribe(new Observer<Object>() {
                            @Override
                            public void onSubscribe(@NonNull Disposable d) {

                            }

                            @Override
                            public void onNext(@NonNull Object o) {

                            }

                            @Override
                            public void onError(@NonNull Throwable e) {
                                error(602, e.getLocalizedMessage());
                            }

                            @Override
                            public void onComplete() {
                                if (fastSyncMode) {
                                    stageDone(SYNC_ATTENDANCE);
                                    continueFastSync();
                                } else {
                                    downloadMarks();
                                }
                            }
                        });
            } catch (Exception e) {
                error(601, e.getLocalizedMessage());
            }
        });
    }

    private String loadAttendanceScrapeScript() {
        StringBuilder script = new StringBuilder();

        try (
                java.io.InputStream inputStream = getApplicationContext().getResources().openRawResource(R.raw.attendance_scrape);
                java.io.BufferedReader reader = new java.io.BufferedReader(
                        new java.io.InputStreamReader(inputStream, java.nio.charset.StandardCharsets.UTF_8)
                )
        ) {
            String line;
            while ((line = reader.readLine()) != null) {
                script.append(line).append('\n');
            }
        } catch (Exception e) {
            error(601, e.getLocalizedMessage());
            return "(function() { return { attendance: [] }; })();";
        }

        String quotedSemesterID = JSONObject.quote(semesterID == null ? "" : semesterID);
        return script.toString().replace("__SEMESTER_ID__", quotedSemesterID);
    }

    private void downloadMarks() {
        updateProgress(R.string.downloading_marks);

        /*
         *  JSON response format
         *
         *  {
         *      "marks": [
         *          {
         *              "slot": "A1",
         *              "course_type": "Theory Only",
         *              "title": "CAT 1",
         *              "score": 26,
         *              "max_score": 30,
         *              "weightage": 13,
         *              "max_weightage": 15,
         *              "average": null
         *              "status": "Present"
         *          },
         *          ...
         *      ]
         *  }
         */
        webView.evaluateJavascript("(function() {" +
                "var data = 'semesterSubId=' + '" + semesterID + "' + '&authorizedID=' + $('#authorizedIDX').val()  + '&_csrf=' + $('input[name=\"_csrf\"]').val();" +
                "var response = {" +
                "    marks: []" +
                "};" +
                "$.ajax({" +
                "    type: 'POST'," +
                "    url : 'examinations/doStudentMarkView'," +
                "    data : data," +
                "    async: false," +
                "    success: function(res) {" +
                "        if(res.toLowerCase().includes('no data found')) {" +
                "            return;" +
                "        }" +
                "        var doc = new DOMParser().parseFromString(res, 'text/html');" +
                "        var table = doc.getElementById('fixedTableContainer');" +
                "        var rows = table.getElementsByTagName('tr');" +
                "        var headings = rows[0].getElementsByTagName('td');" +
                "        var courseTypeIndex, slotIndex;" +
                "        for (var i = 0; i < headings.length; ++i) {" +
                "            var heading = headings[i].innerText.toLowerCase();" +
                "            if (heading.includes('course') && heading.includes('type')) {" +
                "                courseTypeIndex = i;" +
                "            } else if (heading.includes('slot')) {" +
                "                slotIndex = i;" +
                "            }" +
                "        }" +
                "        for (var i = 1; i < rows.length; ++i) {" +
                "            var rawCourseType = rows[i].getElementsByTagName('td')[courseTypeIndex].innerText.trim().toLowerCase();" +
                "            var courseType = (rawCourseType.includes('lab')) ? 'lab' : ((rawCourseType.includes('project')) ? 'project' : 'theory');" +
                "            var slot = rows[i++].getElementsByTagName('td')[slotIndex].innerText.split('+')[0].trim();" +
                "            var innerTable = rows[i].getElementsByTagName('table')[0];" +
                "            var innerRows = innerTable.getElementsByTagName('tr');" +
                "            var innerHeadings = innerRows[0].getElementsByTagName('td');" +
                "            var titleIndex, scoreIndex, maxScoreIndex, weightageIndex, maxWeightageIndex, averageIndex, statusIndex;" +
                "            for (var j = 0; j < innerHeadings.length; ++j) {" +
                "                var innerHeading = innerHeadings[j].innerText.toLowerCase();" +
                "                if (innerHeading.includes('title')) {" +
                "                    titleIndex = j + innerHeadings.length;" +
                "                } else if (innerHeading.includes('max')) {" +
                "                    maxScoreIndex = j + innerHeadings.length;" +
                "                } else if (innerHeading.includes('%')) {" +
                "                    maxWeightageIndex = j + innerHeadings.length;" +
                "                } else if (innerHeading.includes('status')) {" +
                "                    statusIndex = j + innerHeadings.length;" +
                "                } else if (innerHeading.includes('scored')) {" +
                "                    scoreIndex = j + innerHeadings.length;" +
                "                } else if (innerHeading.includes('weightage') && innerHeading.includes('mark')) {" +
                "                    weightageIndex = j + innerHeadings.length;" +
                "                } else if (innerHeading.includes('average')) {" +
                "                    averageIndex = j + innerHeadings.length;" +
                "                }" +
                "            }" +
                "            var innerCells = innerTable.getElementsByTagName('td');" +
                "            while(titleIndex < innerCells.length && scoreIndex < innerCells.length && maxScoreIndex < innerCells.length && weightageIndex < innerCells.length && maxWeightageIndex < innerCells.length && averageIndex < innerCells.length && statusIndex < innerCells.length) {" +
                "                var mark = {};" +
                "                mark.slot = slot;" +
                "                mark.course_type = courseType;" +
                "                mark.title = innerCells[titleIndex].innerText.trim();" +
                "                mark.score = parseFloat(innerCells[scoreIndex].innerText) || 0;" +
                "                mark.max_score = parseFloat(innerCells[maxScoreIndex].innerText) || null;" +
                "                mark.weightage = parseFloat(innerCells[weightageIndex].innerText) || 0;" +
                "                mark.max_weightage = parseFloat(innerCells[maxWeightageIndex].innerText) || null;" +
                "                mark.average = parseFloat(innerCells[averageIndex].innerText) || null;" +
                "                mark.status = innerCells[statusIndex].innerText.trim();" +
                "                response.marks.push(mark);" +
                "                titleIndex += innerHeadings.length;" +
                "                scoreIndex += innerHeadings.length;" +
                "                maxScoreIndex += innerHeadings.length;" +
                "                weightageIndex += innerHeadings.length;" +
                "                maxWeightageIndex += innerHeadings.length;" +
                "                averageIndex += innerHeadings.length;" +
                "                statusIndex += innerHeadings.length;" +
                "            }" +
                "            i += innerRows.length;" +
                "        }" +
                "    }" +
                "});" +
                "return response;" +
                "})();", responseString -> {
            try {
                JSONObject response = new JSONObject(responseString);
                JSONArray marksArray = response.getJSONArray("marks");
                Map<Integer, Mark> marks = new HashMap<>();

                this.cumulativeMarks = new HashMap<>();

                for (int i = 0, j = 0; i < marksArray.length(); ++i) {
                    JSONObject markObject = marksArray.getJSONObject(i);
                    Mark mark = new Mark();

                    int courseType = Course.TYPE_THEORY;

                    if (markObject.getString("course_type").equals("lab")) {
                        courseType = Course.TYPE_LAB;
                    } else if (markObject.getString("course_type").equals("project")) {
                        courseType = Course.TYPE_PROJECT;
                    }

                    mark.id = i + 1;
                    mark.courseId = this.getCourseId(markObject.getString("slot"), courseType);
                    mark.title = this.getStringValue(markObject, "title");
                    mark.score = this.getDoubleValue(markObject, "score");
                    mark.maxScore = this.getDoubleValue(markObject, "max_score");
                    mark.weightage = this.getDoubleValue(markObject, "weightage");
                    mark.maxWeightage = this.getDoubleValue(markObject, "max_weightage");
                    mark.average = this.getDoubleValue(markObject, "average");
                    mark.status = this.getStringValue(markObject, "status");

                    String courseCode = this.getCourseCode(mark.courseId, courseType);
                    Integer courseCredits = this.getCourseCredits(mark.courseId, courseType);

                    if (!this.cumulativeMarks.containsKey(courseCode)) {
                        this.cumulativeMarks.put(courseCode, new CumulativeMark(++j));
                    }

                    Objects.requireNonNull(this.cumulativeMarks.get(courseCode)).courseCode = courseCode;
                    Objects.requireNonNull(this.cumulativeMarks.get(courseCode)).addWeightage(mark.weightage, mark.maxWeightage, courseType, courseCredits);

                    // Generating a unique hash signature to keep a track of read marks
                    mark.signature = (courseCode + markObject.getString("course_type") + mark.title + mark.score).hashCode();
                    marks.put(mark.signature, mark);
                }

                for (Map.Entry<String, CumulativeMark> cumulativeMark : this.cumulativeMarks.entrySet()) {
                    Double theoryTotal = cumulativeMark.getValue().theoryTotal;
                    Double labTotal = cumulativeMark.getValue().labTotal;
                    Double projectTotal = cumulativeMark.getValue().projectTotal;

                    Double theoryMax = cumulativeMark.getValue().theoryMax;
                    Double labMax = cumulativeMark.getValue().labMax;
                    Double projectMax = cumulativeMark.getValue().projectMax;

                    if (theoryTotal == null) {
                        theoryTotal = (double) 0;
                        theoryMax = (double) 0;
                    }

                    if (labTotal == null) {
                        labTotal = (double) 0;
                        labMax = (double) 0;
                    }

                    if (projectTotal == null) {
                        projectTotal = (double) 0;
                        projectMax = (double) 0;
                    }

                    int theoryCredits = cumulativeMark.getValue().theoryCredits;
                    int labCredits = cumulativeMark.getValue().labCredits;
                    int projectCredits = cumulativeMark.getValue().projectCredits;

                    double grandTotal = (theoryTotal * theoryCredits + labTotal * labCredits + projectTotal * projectCredits);
                    double grandMax = (theoryMax * theoryCredits + labMax * labCredits + projectMax * projectCredits);

                    grandTotal /= theoryCredits + labCredits + projectCredits;
                    grandMax /= theoryCredits + labCredits + projectCredits;

                    Objects.requireNonNull(this.cumulativeMarks.get(cumulativeMark.getKey())).grandTotal = grandTotal;
                    Objects.requireNonNull(this.cumulativeMarks.get(cumulativeMark.getKey())).grandMax = grandMax;
                }

                appDatabase.marksDao()
                        .insertMarks(marks)
                        .subscribeOn(Schedulers.single())
                        .observeOn(AndroidSchedulers.mainThread())
                        .subscribe(new CompletableObserver() {
                            @Override
                            public void onSubscribe(@NonNull Disposable d) {
                            }

                            @Override
                            public void onComplete() {
                                if (fastSyncMode) {
                                    stageDone(SYNC_MARKS);
                                    continueFastSync();
                                } else {
                                    downloadGrades();
                                }
                            }

                            @Override
                            public void onError(@NonNull Throwable e) {
                                error(702, e.getLocalizedMessage());
                            }
                        });
            } catch (Exception e) {
                error(701, e.getLocalizedMessage());
            }
        });
    }

    /**
     * Function to download the grades.
     */
    private void downloadGrades() {
        updateProgress(null);

        /*
         *  JSON response format
         *
         *  {
         *      "grades": [
         *          {
         *              "course_code": "CSE1001",
         *              "grade": "S"
         *          },
         *          ...
         *      ],
         *      "gpa": 8.58
         *  }
         */
        webView.evaluateJavascript("(function() {" +
                "var data = 'semesterSubId=' + '" + semesterID + "' + '&authorizedID=' + $('#authorizedIDX').val() + '&_csrf=' + $('input[name=\"_csrf\"]').val();" +
                "var response = {" +
                "    grades: []," +
                "    gpa: null" +
                "};" +
                "$.ajax({" +
                "    type: 'POST'," +
                "    url : 'examinations/examGradeView/doStudentGradeView'," +
                "    data : data," +
                "    async: false," +
                "    success: function(res) {" +
                "        if(res.toLowerCase().includes('no records')) {" +
                "            return;" +
                "        }" +
                "        var doc = new DOMParser().parseFromString(res, 'text/html');" +
                "        var table = doc.getElementsByTagName('table')[0];" +
                "        var headings = table.getElementsByTagName('th');" +
                "        var courseCodeIndex, gradeIndex, creditsIndex, creditsSpan;" +
                "        for (var i = 0; i < headings.length; ++i) {" +
                "            var heading = headings[i].innerText.toLowerCase();" +
                "            if (heading.includes('code')) {" +
                "                courseCodeIndex = i;" +
                "            } else if (heading.includes('credits')) {" +
                "                creditsIndex = i;" +
                "                creditsSpan = headings[i].colSpan;" +
                "            } else if (heading.includes('grade')) {" +
                "                gradeIndex = i;" +
                "            }" +
                "        }" +
                "        if (courseCodeIndex > creditsIndex) {" +
                "            courseCodeIndex += creditsSpan - 1;" +
                "        }" +
                "        if (gradeIndex > creditsIndex) {" +
                "            gradeIndex += creditsSpan - 1;" +
                "        }" +
                "        var cells = table.getElementsByTagName('td');" +
                "        while(courseCodeIndex < cells.length && gradeIndex < cells.length) {" +
                "            var grade = {};" +
                "            grade.course_code = cells[courseCodeIndex].innerText.trim();" +
                "            grade.grade = cells[gradeIndex].innerText.trim();" +
                "            response.grades.push(grade);" +
                "            courseCodeIndex += headings.length - 1;" +
                "            gradeIndex += headings.length - 1;" +
                "        }" +
                "        response.gpa = cells[cells.length - 1].innerText.split(':')[1].trim();" +
                "    }" +
                "});" +
                "return response;" +
                "})();", responseString -> {
            try {
                JSONObject response = new JSONObject(responseString);
                JSONArray gradesArray = response.getJSONArray("grades");

                for (int i = 0; i < gradesArray.length(); ++i) {
                    JSONObject gradesObject = gradesArray.getJSONObject(i);

                    String courseCode = this.getStringValue(gradesObject, "course_code");

                    if (this.cumulativeMarks.containsKey(courseCode)) {
                        Objects.requireNonNull(this.cumulativeMarks.get(courseCode)).grade = gradesObject.getString("grade");
                    }
                }

                this.sharedPreferences.edit().putString("gpa", response.getString("gpa")).apply();

                List<CumulativeMark> cumulativeMarks = new ArrayList<>(this.cumulativeMarks.values());
                MarksDao marksDao = this.appDatabase.marksDao();

                Observable<Object> deleteAllObservable = Observable.fromCompletable(marksDao.deleteCumulativeMarks());
                Observable<Object> insertCumulativeMarks = Observable.fromCompletable(marksDao.insertCumulativeMarks(cumulativeMarks));

                Observable
                        .concat(
                                deleteAllObservable,
                                insertCumulativeMarks
                        )
                        .subscribeOn(Schedulers.single())
                        .observeOn(AndroidSchedulers.mainThread())
                        .subscribe(new Observer<Object>() {
                            @Override
                            public void onSubscribe(@NonNull Disposable d) {
                            }

                            @Override
                            public void onNext(@NonNull Object o) {
                            }

                            @Override
                            public void onError(@NonNull Throwable e) {
                                error(802, e.getLocalizedMessage());
                            }

                            @Override
                            public void onComplete() {
                                if (fastSyncMode) {
                                    stageDone(SYNC_PERFORMANCE);
                                    continueFastSync();
                                } else {
                                    downloadExamSchedule();
                                }
                            }
                        });
            } catch (Exception e) {
                error(801, e.getLocalizedMessage());
            }
        });
    }

    /**
     * Function to scrape grade history for a semester (or list available semesters).
     */
    private void scrapeGradeHistory() {
        this.updateProgress(R.string.downloading_grade_history);

        String script;
        try {
            script = this.loadGradeHistoryScrapeScript();
        } catch (Exception e) {
            gradeHistoryError(e.getLocalizedMessage());
            return;
        }

        this.webView.evaluateJavascript(script, responseString -> {
            try {
                emitGradeHistoryResult(parseGradeHistoryResponse(responseString));
            } catch (Exception e) {
                gradeHistoryError(e.getLocalizedMessage());
            }
        });
    }

    private JSONObject parseGradeHistoryResponse(String responseString) throws Exception {
        try {
            return new JSONObject(responseString);
        } catch (JSONException e) {
            // evaluateJavascript wraps returned strings in quotes; handle double-encoded JSON
            Object parsed = new org.json.JSONTokener(responseString).nextValue();
            if (parsed instanceof String) {
                return new JSONObject((String) parsed);
            } else if (parsed instanceof JSONObject) {
                return (JSONObject) parsed;
            }
            throw e;
        }
    }

    private void emitGradeHistoryResult(JSONObject response) {
        // Inject context into response
        try {
            if (response.optString("semesterSubId", "").isEmpty() && gradeHistorySemesterId != null) {
                response.put("semesterSubId", gradeHistorySemesterId);
            }
            if (response.optString("semesterName", "").isEmpty() && gradeHistorySemesterName != null) {
                response.put("semesterName", gradeHistorySemesterName);
            }
        } catch (JSONException ignored) {
        }

        String scrapeError = response.optString("error", "");
        if (!scrapeError.isEmpty()) {
            // Keep partial data, but surface error message
            try {
                response.put("error", scrapeError);
            } catch (JSONException ignored) {
            }
        }

        try {
            this.callback.onGradeHistoryResult(response);
        } catch (Exception ignored) {
        }

        if (scrapeError.isEmpty()) {
            vibrateSyncComplete();
        }
        this.endService(true);
    }

    private void gradeHistoryError(final String errorMessage) {
        JSONObject error = new JSONObject();

        try {
            error.put("error", errorMessage == null ? "Unknown error" : errorMessage);
            if (gradeHistorySemesterId != null) error.put("semesterSubId", gradeHistorySemesterId);
            if (gradeHistorySemesterName != null) error.put("semesterName", gradeHistorySemesterName);
        } catch (JSONException ignored) {
        }

        try {
            this.callback.onGradeHistoryResult(error);
        } catch (Exception ignored) {
        }

        this.endService(true);
    }

    /**
     * Scrape the Academic Calendar via live-DOM navigation in the logged-in
     * WebView (menu link -> semester -> General class group -> each month),
     * polling until the page-side script signals completion. Used both as a
     * global-sync stage and as a one-shot on-demand fetch from the calendar page.
     */
    @JavascriptInterface
    public void onAcademicCalendarDone(final String payloadJson) {
        new Handler(getApplicationContext().getMainLooper()).post(() -> {
            try {
                JSONObject payload = new JSONObject(payloadJson);
                String error = payload.optString("error", "");
                if ("null".equals(error)) error = "";
                academicCalendarDone(payload.optJSONObject("result"), error.isEmpty() ? null : error);
            } catch (Exception e) {
                academicCalendarDone(null, e.getLocalizedMessage());
            }
        });
    }

    private void startAcademicCalendarDom() {
        this.academicCalendarFinished = false;
        String script;
        try {
            script = this.readAcademicCalendarScrapeTemplate();
        } catch (Exception e) {
            academicCalendarDone(null, e.getLocalizedMessage());
            return;
        }
        String semesterName = sharedPreferences.getString("semester", "");
        script = script.replace("__SEMESTER_NAME__", JSONObject.quote(semesterName == null ? "" : semesterName));
        // Safety timeout scheduled up-front (not in the evaluate callback,
        // which can be dropped if the page navigates during kickoff).
        this.webView.postDelayed(() -> {
            if (!this.academicCalendarFinished) {
                academicCalendarDone(null, "Academic calendar sync timed out");
            }
        }, 120000);
        this.webView.evaluateJavascript(script, null);
    }

    private void academicCalendarDone(@Nullable JSONObject result, @Nullable String error) {
        if (this.academicCalendarFinished) return;
        this.academicCalendarFinished = true;
        JSONObject stored = new JSONObject();
        try {
            if (result == null || error != null) {
                stored.put("error", error == null ? "Academic calendar unavailable" : error);
                // Preserve any previously cached months.
                JSONObject previous = AcademicCalendarStore.read(getApplicationContext());
                if (previous.has("months")) stored.put("months", previous.optJSONObject("months"));
                if (previous.has("semesterName")) stored.put("semesterName", previous.optString("semesterName", ""));
            } else {
                JSONObject months = result.optJSONObject("months");
                JSONObject normalized = new JSONObject();
                if (months != null) {
                    java.util.Iterator<String> labels = months.keys();
                    while (labels.hasNext()) {
                        String label = labels.next();
                        normalized.put(AcademicCalendarStore.monthKey(label), months.optJSONObject(label));
                    }
                }
                stored.put("semesterName", result.optString("semesterName", ""));
                stored.put("classGroup", result.optString("classGroup", ""));
                stored.put("months", normalized);
                stored.put("fetchedAt", Calendar.getInstance().getTimeInMillis());
            }
        } catch (Exception ignored) {
        }
        try {
            // Only overwrite the cache when the scrape actually produced months,
            // or when there is no usable cache yet.
            JSONObject previous = AcademicCalendarStore.read(getApplicationContext());
            boolean hasNewMonths = stored.optJSONObject("months") != null && stored.optJSONObject("months").length() > 0;
            boolean hasOldMonths = previous.optJSONObject("months") != null && previous.optJSONObject("months").length() > 0;
            if (hasNewMonths || !hasOldMonths) {
                AcademicCalendarStore.write(getApplicationContext(), stored);
            }
        } catch (Exception ignored) {
        }

        if (this.academicCalendarFromFastSync) {
            // Fast-sync stage finished (successfully or not): continue the
            // fast-sync chain instead of the global/on-demand completion.
            this.academicCalendarFromFastSync = false;
            stageDone(SYNC_ACADEMIC_CALENDAR);
            continueFastSync();
            return;
        }
        if (this.academicCalendarFromGlobal && !this.academicCalendarMode) {
            // Global sync ends here. Grade history is deliberately NOT part
            // of global sync (it is slow, semester-by-semester); it is only
            // fetched by its Fast Sync row (see continueFastSync).
            this.academicCalendarFromGlobal = false;
            finishUp();
            return;
        }
        try {
            if (this.callback != null) this.callback.onAcademicCalendarResult(stored);
        } catch (Exception ignored) {
        }
        if (result != null && error == null) {
            vibrateSyncComplete();
        }
        this.endService(true);
    }

    private String readAcademicCalendarScrapeTemplate() {
        StringBuilder script = new StringBuilder();
        try (
                java.io.InputStream inputStream = getApplicationContext().getResources().openRawResource(R.raw.academic_calendar_dom);
                java.io.BufferedReader reader = new java.io.BufferedReader(
                        new java.io.InputStreamReader(inputStream, java.nio.charset.StandardCharsets.UTF_8)
                )
        ) {
            String line;
            while ((line = reader.readLine()) != null) {
                script.append(line).append('\n');
            }
        } catch (Exception e) {
            throw new IllegalStateException(e.getLocalizedMessage());
        }
        return script.toString();
    }

    /**
     * Fast Sync only: scrape grade history for every semester listed by VTOP
     * and persist all scans. Global sync no longer runs this (too slow);
     * the Fast Sync "Grade / Marks History" row (and Academic Journey,
     * which bundles it) are the only triggers.
     */
    private void downloadGradeHistory() {
        this.updateProgress(R.string.downloading_grade_history);

        String template;
        try {
            template = this.readGradeHistoryScrapeTemplate();
        } catch (Exception e) {
            persistGradeHistoryError(e.getLocalizedMessage());
            stageDone(SYNC_GRADE_HISTORY);
            if (fastSyncMode) {
                continueFastSync();
            } else {
                finishUp();
            }
            return;
        }

        String listScript = template
                .replace("__SEMESTER_ID__", JSONObject.quote(""))
                .replace("__SEMESTER_NAME__", JSONObject.quote(""))
                .replace("__SCRAPE_DETAILS__", "false");

        try {
            this.webView.evaluateJavascript(listScript, responseString -> {
                JSONObject listing;
                try {
                    listing = parseGradeHistoryResponse(responseString);
                } catch (Exception e) {
                    listing = new JSONObject();
                    try { listing.put("error", e.getLocalizedMessage()); } catch (JSONException ignored) { }
                }

                List<JSONObject> semesters = new ArrayList<>();
                JSONArray semesterArray = listing.optJSONArray("semesters");
                JSONArray persistedSemesters = new JSONArray();

                if (semesterArray != null) {
                    for (int i = 0; i < semesterArray.length(); ++i) {
                        JSONObject semesterObject = semesterArray.optJSONObject(i);
                        if (semesterObject == null) continue;

                        String id = semesterObject.optString("id", "").trim();
                        String name = semesterObject.optString("name", "").trim();
                        if (id.isEmpty()) continue;

                        JSONObject normalized = new JSONObject();
                        try {
                            normalized.put("id", id);
                            normalized.put("name", name);
                        } catch (JSONException ignored) { }

                        semesters.add(normalized);
                        persistedSemesters.put(normalized);
                    }
                }

                try {
                    JSONObject store = GradeHistoryStore.read(getApplicationContext());
                    store.put("semesters", persistedSemesters);
                    // Keep previous scans for semesters that still exist (the
                    // per-semester scan overwrites its own entry and carries
                    // over per-course details — see scanNextGradeHistorySemester);
                    // drop only scans for semesters no longer listed.
                    JSONObject previousScans = store.optJSONObject("scans");
                    JSONObject retainedScans = new JSONObject();
                    if (previousScans != null) {
                        for (int pi = 0; pi < persistedSemesters.length(); ++pi) {
                            JSONObject listed = persistedSemesters.optJSONObject(pi);
                            if (listed == null) continue;
                            String listedId = listed.optString("id", "");
                            JSONObject previousScan = previousScans.optJSONObject(listedId);
                            if (previousScan != null) retainedScans.put(listedId, previousScan);
                        }
                    }
                    store.put("scans", retainedScans);
                    store.put("error", listing.optString("error", ""));
                    GradeHistoryStore.write(getApplicationContext(), store);
                } catch (Exception ignored) {
                }

                scanNextGradeHistorySemester(template, semesters, 0);
            });
        } catch (Exception e) {
            persistGradeHistoryError(e.getLocalizedMessage());
            stageDone(SYNC_GRADE_HISTORY);
            if (fastSyncMode) {
                continueFastSync();
            } else {
                finishUp();
            }
        }
    }

    private void scanNextGradeHistorySemester(String template, List<JSONObject> semesters, int index) {
        if (index >= semesters.size()) {
            try {
                JSONObject store = GradeHistoryStore.read(getApplicationContext());
                // Prune the persisted semester list to semesters that actually
                // yielded courses: VTOP's grade-view dropdown lists every
                // term/program variant (85 entries), most of them empty.
                JSONObject allScans = store.optJSONObject("scans");
                JSONArray listed = store.optJSONArray("semesters");
                if (allScans != null && listed != null) {
                    JSONArray withData = new JSONArray();
                    for (int li = 0; li < listed.length(); ++li) {
                        JSONObject listedObj = listed.optJSONObject(li);
                        if (listedObj == null) continue;
                        JSONObject scan = allScans.optJSONObject(listedObj.optString("id", ""));
                        JSONArray courses = scan == null ? null : scan.optJSONArray("courses");
                        if (courses != null && courses.length() > 0) withData.put(listedObj);
                    }
                    if (withData.length() > 0) store.put("semesters", withData);
                }
                store.put("syncedAt", Calendar.getInstance().getTimeInMillis());
                GradeHistoryStore.write(getApplicationContext(), store);
            } catch (Exception ignored) {
            }

            stageDone(SYNC_GRADE_HISTORY);
            if (fastSyncMode) {
                // Continue the chain (e.g. Academic Calendar may still be
                // pending) instead of finishing immediately.
                continueFastSync();
            } else {
                finishUp();
            }
            return;
        }

        JSONObject semester = semesters.get(index);
        String semesterSubId = semester.optString("id", "").trim();
        String semesterName = semester.optString("name", "").trim();

        notification.setContentTitle(getString(R.string.downloading_grade_history));
        notification.setContentText((index + 1) + " / " + semesters.size() + "  " + semesterName);
        notificationManager.notify(SettingsRepository.NOTIFICATION_ID_VTOP_DOWNLOAD, notification.build());

        // Per-course detail requests (one HTTP call per course, for class
        // stats/assessments) are only needed by the Grade History page. When
        // this stage is running solely as the Academic Journey prerequisite,
        // scan light (course grades/credits/GPA only): a full scan is ~90
        // sequential VTOP requests and blows the Journey watchdog timeout.
        boolean scrapeDetails = this.fastSyncDirectGradeHistory || !wants(SYNC_JOURNEY);
        String script = template
                .replace("__SEMESTER_ID__", JSONObject.quote(semesterSubId))
                .replace("__SEMESTER_NAME__", JSONObject.quote(semesterName))
                .replace("__SCRAPE_DETAILS__", scrapeDetails ? "true" : "false");

        try {
            this.webView.evaluateJavascript(script, responseString -> {
                JSONObject scan;
                try {
                    scan = parseGradeHistoryResponse(responseString);
                } catch (Exception e) {
                    scan = new JSONObject();
                    try { scan.put("error", e.getLocalizedMessage()); } catch (JSONException ignored) { }
                }

                try {
                    scan.put("semesterSubId", semesterSubId);
                    scan.put("semesterName", semesterName);
                    scan.remove("semesters");   // avoid duplicating full listing in every semester
                } catch (JSONException ignored) {
                }

                try {
                    JSONObject store = GradeHistoryStore.read(getApplicationContext());
                    JSONObject scans = store.optJSONObject("scans");
                    if (scans == null) {
                        scans = new JSONObject();
                        store.put("scans", scans);
                    }
                    // Light (Journey) scans have no per-course details; carry
                    // over details from a previous full scan of this semester
                    // so a Journey sync doesn't wipe them from the store.
                    JSONObject previousScan = scans.optJSONObject(semesterSubId);
                    if (previousScan != null) {
                        JSONArray newCourses = scan.optJSONArray("courses");
                        JSONArray oldCourses = previousScan.optJSONArray("courses");
                        if (newCourses != null && oldCourses != null) {
                            for (int ci = 0; ci < newCourses.length(); ++ci) {
                                JSONObject newCourse = newCourses.optJSONObject(ci);
                                if (newCourse == null || !newCourse.isNull("details")) continue;
                                String code = newCourse.optString("courseCode", "");
                                for (int oi = 0; oi < oldCourses.length(); ++oi) {
                                    JSONObject oldCourse = oldCourses.optJSONObject(oi);
                                    if (oldCourse != null && code.equals(oldCourse.optString("courseCode", ""))
                                            && !oldCourse.isNull("details")) {
                                        newCourse.put("details", oldCourse.optJSONObject("details"));
                                        break;
                                    }
                                }
                            }
                        }
                    }
                    scans.put(semesterSubId, scan);
                    GradeHistoryStore.write(getApplicationContext(), store);
                } catch (Exception ignored) {
                }

                scanNextGradeHistorySemester(template, semesters, index + 1);
            });
        } catch (Exception e) {
            persistGradeHistoryError(e.getLocalizedMessage());
            scanNextGradeHistorySemester(template, semesters, index + 1);
        }
    }

    private void persistGradeHistoryError(@Nullable String errorMessage) {
        try {
            JSONObject store = GradeHistoryStore.read(getApplicationContext());
            store.put("error", errorMessage == null ? "Unknown error" : errorMessage);
            GradeHistoryStore.write(getApplicationContext(), store);
        } catch (Exception ignored) {
        }
    }

    private String loadGradeHistoryScrapeScript() {
        String semesterSubId = gradeHistorySemesterId == null ? "" : gradeHistorySemesterId;
        String semesterName = gradeHistorySemesterName == null ? "" : gradeHistorySemesterName;
        return buildGradeHistoryScrapeScript(semesterSubId, semesterName, !semesterSubId.isEmpty());
    }

    private String buildGradeHistoryScrapeScript(String semesterSubId, String semesterName, boolean scrapeDetails) {
        return readGradeHistoryScrapeTemplate()
                .replace("__SEMESTER_ID__", JSONObject.quote(semesterSubId == null ? "" : semesterSubId))
                .replace("__SEMESTER_NAME__", JSONObject.quote(semesterName == null ? "" : semesterName))
                .replace("__SCRAPE_DETAILS__", scrapeDetails ? "true" : "false");
    }

    private String readGradeHistoryScrapeTemplate() {
        StringBuilder script = new StringBuilder();

        try (
                java.io.InputStream inputStream = getApplicationContext().getResources().openRawResource(R.raw.grade_history_scrape);
                java.io.BufferedReader reader = new java.io.BufferedReader(
                        new java.io.InputStreamReader(inputStream, java.nio.charset.StandardCharsets.UTF_8)
                )
        ) {
            String line;
            while ((line = reader.readLine()) != null) {
                script.append(line).append('\n');
            }
        } catch (Exception e) {
            throw new IllegalStateException(e.getLocalizedMessage());
        }

        return script.toString();
    }

    /**
     * Function to download the exam schedule.
     */
    private void downloadExamSchedule() {
        updateProgress(R.string.downloading_exam_schedule);

        /*
         *  JSON response format
         *
         *  {
         *      "FAT": [
         *          {
         *              "slot": "A1",
         *              "date": "01-JAN-2020",
         *              "start_time": "9:30 AM",
         *              "end_time": "12:30 PM",
         *              "venue": "DB-101",
         *              "seat_location": "R1C1",
         *              "seat_number": 1
         *          },
         *          ...
         *      ],
         *      ...
         *  }
         */
        webView.evaluateJavascript("(function() {" +
                "var data = 'semesterSubId=' + '" + semesterID + "' + '&authorizedID=' + $('#authorizedIDX').val()  + '&_csrf=' + $('input[name=\"_csrf\"]').val();" +
                "var response = {};" +
                "$.ajax({" +
                "    type: 'POST'," +
                "    url: 'examinations/doSearchExamScheduleForStudent'," +
                "    data: data," +
                "    async: false," +
                "    success: function(res) {" +
                "        if(res.toLowerCase().includes('not found')) {" +
                "            return;" +
                "        }" +
                "        var doc = new DOMParser().parseFromString(res, 'text/html');" +
                "        var slotIndex, dateIndex, timingIndex, venueIndex, locationIndex, numberIndex;" +
                "        var columns = doc.getElementsByTagName('tr')[0].getElementsByTagName('td');" +
                "        for (var i = 0; i < columns.length; ++i) {" +
                "            var heading = columns[i].innerText.toLowerCase();" +
                "            if (heading.includes('slot')) {" +
                "                slotIndex = i;" +
                "            } else if (heading.includes('date')) {" +
                "                dateIndex = i;" +
                "            } else if (heading.includes('exam') && heading.includes('time')) {" +
                "                timingIndex = i;" +
                "            } else if (heading.includes('venue')) {" +
                "                venueIndex = i;" +
                "            } else if (heading.includes('location')) {" +
                "                locationIndex = i;" +
                "            } else if (heading.includes('seat') && heading.includes('no.')) {" +
                "                numberIndex = i;" +
                "            }" +
                "        }" +
                "        var examTitle = '', exam = {}, cells = doc.getElementsByTagName('td');" +
                "        for (var i = columns.length; i < cells.length; ++i) {" +
                "            if (cells[i].colSpan > 1) {" +
                "                examTitle = cells[i].innerText.trim();" +
                "                response[examTitle] = [];" +
                "                continue;" +
                "            }" +
                "            var index = (i - Object.keys(response).length) % columns.length;" +
                "            if (index == slotIndex) {" +
                "                exam.slot = cells[i].innerText.trim().split('+')[0];" +
                "            } else if (index == dateIndex) {" +
                "                var date = cells[i].innerText.trim().toUpperCase();" +
                "                exam.date = date == '' ? null : date;" +
                "            } else if (index == timingIndex) {" +
                "                var timings = cells[i].innerText.trim().split('-');" +
                "                if (timings.length == 2) {" +
                "                    exam.start_time = timings[0].trim();" +
                "                    exam.end_time = timings[1].trim();" +
                "                } else {" +
                "                    exam.start_time = null;" +
                "                    exam.end_time = null;" +
                "                }" +
                "            } else if (index == venueIndex) {" +
                "                var venue = cells[i].innerText.trim();" +
                "                exam.venue = venue.replace(/-/g,'') == '' ? null : venue;" +
                "            } else if (index == locationIndex) {" +
                "                var location = cells[i].innerText.trim();" +
                "                exam.seat_location = location.replace(/-/g,'') == '' ? null : location;" +
                "            } else if (index == numberIndex) {" +
                "                var number = cells[i].innerText.trim();" +
                "                exam.seat_number = number.replace(/-/g,'') == '' ? null : parseInt(number);" +
                "            }" +
                "            if (Object.keys(exam).length == 7) {" +
                "                response[examTitle].push(exam);" +
                "                exam = {};" +
                "            }" +
                "        }" +
                "    }" +
                "});" +
                "return response;" +
                "})();", responseString -> {
            try {
                JSONObject response = new JSONObject(responseString);
                Iterator<String> keys = response.keys();
                List<Exam> exams = new ArrayList<>();

                SimpleDateFormat dateFormat = new SimpleDateFormat("dd-MMM-yyyy", Locale.ENGLISH);
                SimpleDateFormat dateTimeFormat = new SimpleDateFormat("dd-MMM-yyyy hh:mm a", Locale.ENGLISH);

                int index = 1;

                while (keys.hasNext()) {
                    String key = keys.next();
                    JSONArray examsArray = response.getJSONArray(key);

                    for (int i = 0; i < examsArray.length(); ++i) {
                        JSONObject examObject = examsArray.getJSONObject(i);
                        Exam exam = new Exam();
                        Pattern pattern = Pattern.compile("\\d");
                        Matcher matcher = pattern.matcher(key);

                        exam.id = ++index;
                        exam.courseId = getCourseId(examObject.getString("slot"), Course.TYPE_THEORY);
                        exam.title = key;

                        if (matcher.find()) {
                            exam.title = new StringBuilder(key).insert(matcher.start(), " ").toString().trim().replaceAll(" +", " ");
                        }

                        if (!examObject.isNull("date")) {
                            if (!examObject.isNull("start_time")) {
                                exam.startTime = Objects.requireNonNull(dateTimeFormat.parse(examObject.getString("date") + " " + examObject.getString("start_time"))).getTime();
                            } else {
                                exam.startTime = Objects.requireNonNull(dateFormat.parse(examObject.getString("date"))).getTime();
                            }

                            if (!examObject.isNull("end_time")) {
                                exam.endTime = Objects.requireNonNull(dateTimeFormat.parse(examObject.getString("date") + " " + examObject.getString("end_time"))).getTime();
                            }
                        }

                        exam.venue = getStringValue(examObject, "venue");
                        exam.seatLocation = getStringValue(examObject, "seat_location");
                        exam.seatNumber = getIntegerValue(examObject, "seat_number");

                        exams.add(exam);
                    }
                }

                SettingsRepository.setExamNotifications(this.getApplicationContext(), exams);

                ExamsDao examsDao = appDatabase.examsDao();

                Observable<Object> deleteAllObservable = Observable.fromCompletable(examsDao.deleteAll());
                Observable<Object> insertExamsObservable = Observable.fromCompletable(examsDao.insert(exams));

                Observable
                        .concat(
                                deleteAllObservable,
                                insertExamsObservable
                        )
                        .subscribeOn(Schedulers.single())
                        .observeOn(AndroidSchedulers.mainThread())
                        .subscribe(new Observer<Object>() {
                            @Override
                            public void onSubscribe(@NonNull Disposable d) {
                            }

                            @Override
                            public void onNext(@NonNull Object o) {
                            }

                            @Override
                            public void onError(@NonNull Throwable e) {
                                error(902, e.getLocalizedMessage());
                            }

                            @Override
                            public void onComplete() {
                                if (fastSyncMode) {
                                    stageDone(SYNC_EXAMS);
                                    continueFastSync();
                                } else {
                                    downloadProctor();
                                }
                            }
                        });
            } catch (Exception e) {
                error(901, e.getLocalizedMessage());
            }
        });
    }

    /**
     * Function to download the proctor info. (1 / 2 - Staff info)
     */
    private void downloadProctor() {
        updateProgress(R.string.downloading_staff);
        /*
         *  JSON response format
         *
         *  {
         *      "proctor" [
         *          {
         *              "key": "",
         *              "value": ""
         *          },
         *          ...
         *      ]
         *  }
         */
        webView.evaluateJavascript("(function() {" +
                "var data = 'verifyMenu=true&winImage=' + $('#winImage').val() + '&authorizedID=' + $('#authorizedIDX').val() + '&_csrf=' + $('input[name=\"_csrf\"]').val() + '&nocache=@(new Date().getTime())';" +
                "var response = {" +
                "    proctor: []" +
                "};" +
                "$.ajax({" +
                "    type: 'POST'," +
                "    url : 'proctor/viewProctorDetails'," +
                "    data : data," +
                "    async: false," +
                "    success: function(res) {" +
                "        var doc = new DOMParser().parseFromString(res, 'text/html');" +
                "        var cells = doc.getElementById('showDetails').getElementsByTagName('td');" +
                "        for(var i = 0; i < cells.length; ++i) {" +
                "            if(cells[i].innerHTML.includes('img')) {" +
                "                continue;" +
                "            }" +
                "            var record = {};" +
                "            record.key = cells[i].innerText.trim() || null;" +
                "            record.value = cells[++i].innerText.trim() || null;" +
                "            response.proctor.push(record);" +
                "        }" +
                "    }" +
                "});" +
                "return response;" +
                "})();", responseString -> {
            try {
                JSONObject response = new JSONObject(responseString);
                JSONArray proctorArray = response.getJSONArray("proctor");
                List<Staff> staff = new ArrayList<>();

                for (int i = 0; i < proctorArray.length(); ++i) {
                    JSONObject proctorObject = proctorArray.getJSONObject(i);
                    Staff staffItem = new Staff();

                    staffItem.id = i + 1;
                    staffItem.type = "proctor";
                    staffItem.key = this.getStringValue(proctorObject, "key");
                    staffItem.value = this.getStringValue(proctorObject, "value");

                    staff.add(staffItem);
                }

                StaffDao staffDao = appDatabase.staffDao();

                Observable<Object> deleteAllObservable = Observable.fromCompletable(staffDao.deleteAll());
                Observable<Object> insertStaffObservable = Observable.fromCompletable(staffDao.insert(staff));

                Observable
                        .concat(
                                deleteAllObservable,
                                insertStaffObservable
                        )
                        .subscribeOn(Schedulers.single())
                        .observeOn(AndroidSchedulers.mainThread())
                        .subscribe(new Observer<Object>() {
                            @Override
                            public void onSubscribe(@NonNull Disposable d) {
                            }

                            @Override
                            public void onNext(@NonNull Object o) {
                            }

                            @Override
                            public void onError(@NonNull Throwable e) {
                                error(1002, e.getLocalizedMessage());
                            }

                            @Override
                            public void onComplete() {
                                downloadDeanHOD(staff.size());
                            }
                        });
            } catch (Exception e) {
                error(1001, e.getLocalizedMessage());
            }
        });
    }

    /**
     * Function to download the HOD & Dean info. (2 / 2 - Staff info)
     */
    private void downloadDeanHOD(final int lastIndex) {
        updateProgress(null);
        /*
         *  JSON response format
         *
         *  {
         *      "dean": [
         *          {
         *              "key": "",
         *              "value": ""
         *          },
         *          ...
         *      ],
         *      "hod": [
         *          {
         *              "key": "",
         *              "value": ""
         *          },
         *          ...
         *      ],
         *  }
         */
        webView.evaluateJavascript("(function() {" +
                "var data = 'verifyMenu=true&winImage=' + $('#winImage').val() + '&authorizedID=' + $('#authorizedIDX').val() + '&_csrf=' + $('input[name=\"_csrf\"]').val() + '&nocache=@(new Date().getTime())';" +
                "var response = {};" +
                "$.ajax({" +
                "    type: 'POST'," +
                "    url : 'hrms/viewHodDeanDetails'," +
                "    data : data," +
                "    async: false," +
                "    success: function(res) {" +
                "        var doc = new DOMParser().parseFromString(res, 'text/html');" +
                "        var tables = doc.getElementsByTagName('table');" +
                "        var headings = doc.getElementsByTagName('h3');" +
                "        for (var i = 0; i < tables.length; ++i) {" +
                "            var heading = headings[i].innerText.toLowerCase().trim();" +
                "            var cells = tables[i].getElementsByTagName('td');" +
                "            response[heading] = [];" +
                "            for (var j = 0; j < cells.length; ++j) {" +
                "                if(cells[j].innerHTML.includes('img')) {" +
                "                    continue;" +
                "                }" +
                "                var record = {};" +
                "                record.key = cells[j].innerText.trim() || null;" +
                "                record.value = cells[++j].innerText.trim() || null;" +
                "                response[heading].push(record);" +
                "            }" +
                "        }" +
                "    }" +
                "});" +
                "return response;" +
                "})();", responseString -> {
            try {
                JSONObject response = new JSONObject(responseString);
                Iterator<String> keys = response.keys();
                List<Staff> staff = new ArrayList<>();
                int index = lastIndex;

                while (keys.hasNext()) {
                    String staffType = keys.next();
                    JSONArray staffArray = response.getJSONArray(staffType);

                    if (staffType.contains("dean")) {
                        staffType = "dean";
                    } else if (staffType.contains("hod")) {
                        staffType = "hod";
                    } else {
                        staffType = staffType.toLowerCase();
                    }

                    for (int i = 0; i < staffArray.length(); ++i) {
                        JSONObject staffObject = staffArray.getJSONObject(i);
                        Staff staffItem = new Staff();

                        staffItem.id = ++index;
                        staffItem.type = staffType;
                        staffItem.key = this.getStringValue(staffObject, "key");
                        staffItem.value = this.getStringValue(staffObject, "value");

                        staff.add(staffItem);
                    }
                }

                StaffDao staffDao = appDatabase.staffDao();
                staffDao
                        .insert(staff)
                        .subscribeOn(Schedulers.single())
                        .observeOn(AndroidSchedulers.mainThread())
                        .subscribe(new CompletableObserver() {
                            @Override
                            public void onSubscribe(@NonNull Disposable d) {
                            }

                            @Override
                            public void onComplete() {
                                if (fastSyncMode) {
                                    stageDone(SYNC_STAFF);
                                    continueFastSync();
                                } else {
                                    checkDues();
                                }
                            }

                            @Override
                            public void onError(@NonNull Throwable e) {
                                error(1004, e.getLocalizedMessage());
                            }
                        });
            } catch (Exception e) {
                error(1003, e.getLocalizedMessage());
            }
        });
    }

    /**
     * Function to check for any payment dues.
     */
    private void checkDues() {
        updateProgress(null);

        /*
         *  JSON response format
         *
         *  {
         *      "due_payments": true|false
         *  }
         */
        webView.evaluateJavascript("(function() {" +
                "var data = 'verifyMenu=true&winImage=' + $('#winImage').val() + '&authorizedID=' + $('#authorizedIDX').val() + '&_csrf=' + $('input[name=\"_csrf\"]').val() + '&nocache=@(new Date().getTime())';" +
                "var response = {};" +
                "$.ajax({" +
                "    type: 'POST'," +
                "    url : 'p2p/Payments'," +
                "    data : data," +
                "    async: false," +
                "    success: function(res) {" +
                "        if (res.toLowerCase().includes('no payment dues')) {" +
                "            response.due_payments = false;" +
                "        } else {" +
                "            response.due_payments = true;" +
                "        }" +
                "    }" +
                "});" +
                "return response;" +
                "})();", responseString -> {
            try {
                JSONObject response = new JSONObject(responseString);
                boolean duePayments = response.getBoolean("due_payments");

                if (duePayments) {
                    sharedPreferences.edit().putBoolean("duePayments", true).apply();
                } else {
                    sharedPreferences.edit().remove("duePayments").apply();
                }
            } catch (Exception e) {
                // Due-payment lookup must not block grade history sync.
                FirebaseCrashlytics.getInstance().log("VTOP error 1203. " + e.getLocalizedMessage());
            }

            if (fastSyncMode) {
                continueFastSync();
            } else {
                this.academicCalendarFromGlobal = true;
                startAcademicCalendarDom();
            }
        });
    }

    /**
     * Function to make final changes before signing the user in.
     */
    private void finishUp() {
        vibrateSyncComplete();
        this.notification.setContentTitle(getString(R.string.completing_sync));
        this.notification.setProgress(0, 0, true);
        this.notification.setContentText(null);

        this.notificationManager.notify(SettingsRepository.NOTIFICATION_ID_VTOP_DOWNLOAD, this.notification.build());

        this.sharedPreferences.edit().putBoolean("isVTOPSignedIn", true).apply();
        this.sharedPreferences.edit().putLong("lastRefreshed", Calendar.getInstance().getTimeInMillis()).apply();

        // Firebase Analytics Logging
        FirebaseAnalytics.getInstance(this).logEvent("data_sync", new Bundle());

        try {
            this.callback.onComplete();
        } catch (Exception ignored) {
        }

        this.endService(true);
    }

    /**
     * Function to get the slot ID using the slot.
     *
     * @param slot Ex: "A1", "L21", etc.
     * @return The slot ID
     */
    private Integer getSlotId(String slot, int courseType) {
        // Slot maps are only built by downloadCourses(); guard against null
        // (e.g. a stage running without its COURSES prerequisite) instead of NPE-ing.
        switch (courseType) {
            case Course.TYPE_LAB:
                if (this.labSlots == null || !this.labSlots.containsKey(slot)) {
                    return null;
                }

                return Objects.requireNonNull(this.labSlots.get(slot)).id;
            case Course.TYPE_PROJECT:
                if (this.projectSlots == null || !this.projectSlots.containsKey(slot)) {
                    return null;
                }

                return Objects.requireNonNull(this.projectSlots.get(slot)).id;
            default:
                if (this.theorySlots == null || !this.theorySlots.containsKey(slot)) {
                    return null;
                }

                return Objects.requireNonNull(this.theorySlots.get(slot)).id;
        }
    }

    /**
     * Function to get the course ID using the slot.
     *
     * @param slot Ex: "A1", "L21", etc.
     * @return The course ID
     */
    private Integer getCourseId(String slot, int courseType) {
        switch (courseType) {
            case Course.TYPE_LAB:
                if (this.labSlots == null || !this.labSlots.containsKey(slot)) {
                    return null;
                }

                return Objects.requireNonNull(this.labSlots.get(slot)).courseId;
            case Course.TYPE_PROJECT:
                if (this.projectSlots == null || !this.projectSlots.containsKey(slot)) {
                    return null;
                }

                return Objects.requireNonNull(this.projectSlots.get(slot)).courseId;
            default:
                if (this.theorySlots == null || !this.theorySlots.containsKey(slot)) {
                    return null;
                }

                return Objects.requireNonNull(this.theorySlots.get(slot)).courseId;
        }
    }

    /**
     * Function to get the course credits using the course ID.
     *
     * @param courseId The course ID as saved in the database
     * @return The number of credits for that course
     */
    private Integer getCourseCredits(Integer courseId, int courseType) {
        switch (courseType) {
            case Course.TYPE_LAB:
                if (this.labCourses == null || !this.labCourses.containsKey(courseId)) {
                    return null;
                }

                return Objects.requireNonNull(this.labCourses.get(courseId)).credits;
            case Course.TYPE_PROJECT:
                if (this.projectCourses == null || !this.projectCourses.containsKey(courseId)) {
                    return null;
                }

                return Objects.requireNonNull(this.projectCourses.get(courseId)).credits;
            default:
                if (this.theoryCourses == null || !this.theoryCourses.containsKey(courseId)) {
                    return null;
                }

                return Objects.requireNonNull(this.theoryCourses.get(courseId)).credits;
        }
    }

    /**
     * Function to get the course code using the course ID.
     *
     * @param courseId The course ID as saved in the database
     * @return The course code of that course
     */
    private String getCourseCode(Integer courseId, int courseType) {
        switch (courseType) {
            case Course.TYPE_LAB:
                if (this.labCourses == null || !this.labCourses.containsKey(courseId)) {
                    return null;
                }

                return Objects.requireNonNull(this.labCourses.get(courseId)).code;
            case Course.TYPE_PROJECT:
                if (this.projectCourses == null || !this.projectCourses.containsKey(courseId)) {
                    return null;
                }

                return Objects.requireNonNull(this.projectCourses.get(courseId)).code;
            default:
                if (this.theoryCourses == null || !this.theoryCourses.containsKey(courseId)) {
                    return null;
                }

                return Objects.requireNonNull(this.theoryCourses.get(courseId)).code;
        }
    }

    /**
     * Function to get the String value from a JSON object using a key.
     *
     * @param jsonObject The JSON object to be used
     * @param key        The key to be used to get the value
     * @return The value stored or null if the key wasn't present
     */
    private String getStringValue(JSONObject jsonObject, String key) throws JSONException {
        if (!jsonObject.has(key) || jsonObject.isNull(key)) {
            return null;
        }

        return jsonObject.getString(key);
    }

    /**
     * Function to get the Integer value from a JSON object using a key.
     *
     * @param jsonObject The JSON object to be used
     * @param key        The key to be used to get the value
     * @return The value stored or null if the key wasn't present
     */
    private Integer getIntegerValue(JSONObject jsonObject, String key) throws JSONException {
        if (!jsonObject.has(key) || jsonObject.isNull(key)) {
            return null;
        }

        return jsonObject.getInt(key);
    }

    /**
     * Function to get the Double value from a JSON object using a key.
     *
     * @param jsonObject The JSON object to be used
     * @param key        The key to be used to get the value
     * @return The value stored or null if the key wasn't present
     */
    private Double getDoubleValue(JSONObject jsonObject, String key) throws JSONException {
        if (!jsonObject.has(key) || jsonObject.isNull(key)) {
            return null;
        }

        return jsonObject.getDouble(key);
    }

    public interface Callback {
        void onRequestCaptcha(int captchaType, Bitmap bitmap, WebView webView);

        void onCaptchaComplete();

        void onRequestSemester(String[] semesters);

        void onServiceEnd();

        void onForceSignOut();

        void onComplete();

        void onGradeHistoryResult(org.json.JSONObject result);

        default void onAcademicCalendarResult(org.json.JSONObject result) {
        }
    }

    public class ServiceBinder extends Binder {
        public VTOPService getService() {
            return VTOPService.this;
        }

        public void setCallback(Callback mCallback) {
            callback = mCallback;
        }
    }

    private enum PageState {LANDING, LOGIN, HOME}
}

/*
 * Error codes
 *
 * Error 101    Errors connecting to the server
 * Error 102    Error fetching user credentials
 * Error 103    Error opening sign in page
 * Error 104    Error getting captcha type
 * Error 105    Error getting default captcha image
 * Error 106    Error while attempting to sign in
 * Error 107    Unauthorised user agent used
 *
 * Error 201    Error fetching list of semesters
 *
 * Error 301    Error fetching user's name
 * Error 302    Error fetching user's credits & GPA
 *
 * Error 401    Error downloading courses
 * Error 402    Error saving courses to the database
 *
 * Error 501    Error downloading timetable
 * Error 502    Error saving timetable to the database
 *
 * Error 601    Error downloading attendance
 * Error 602    Error saving attendance to the database
 *
 * Error 701    Error downloading marks
 * Error 702    Error saving marks to the database
 *
 * Error 801    Error downloading grades
 * Error 802    Error saving grades to the database
 *
 * Error 901    Error downloading exam schedule
 * Error 902    Error saving exam schedule to the database
 *
 * Error 1001   Error downloading proctor info
 * Error 1002   Error saving proctor info to the database
 * Error 1003   Error downloading dean & hod info
 * Error 1004   Error saving dean & hod info to the database
 *
 *
 * Error 1203   Error checking for due payments
 */
