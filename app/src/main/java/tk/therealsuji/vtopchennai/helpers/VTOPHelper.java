package tk.therealsuji.vtopchennai.helpers;

import android.app.Activity;
import android.app.Dialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.InsetDrawable;
import android.os.IBinder;
import android.util.DisplayMetrics;
import android.view.View;
import android.webkit.WebView;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.FragmentActivity;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.shape.MaterialShapeDrawable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Objects;

import tk.therealsuji.vtopchennai.R;
import tk.therealsuji.vtopchennai.fragments.dialogs.ReCaptchaDialogFragment;
import tk.therealsuji.vtopchennai.services.VTOPService;

public class VTOPHelper {
    private static final int MAX_AUTO_CAPTCHA_ATTEMPTS = 3;

    boolean isBound;
    Context context;
    Initiator initiator;
    Intent vtopServiceIntent;
    SharedPreferences sharedPreferences;
    VTOPService vtopService;

    Dialog captchaDialog;
    ReCaptchaDialogFragment reCaptchaDialogFragment;
    int autoCaptchaAttempts;

    GradeHistoryCallback gradeHistoryCallback;
    AcademicCalendarCallback academicCalendarCallback;

    private final ServiceConnection serviceConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName componentName, IBinder iBinder) {
            VTOPService.ServiceBinder serviceBinder = (VTOPService.ServiceBinder) iBinder;

            vtopService = serviceBinder.getService();
            isBound = true;

            serviceBinder.setCallback(new VTOPService.Callback() {

                /**
                 * This function is to ask the user to solve the captcha in order
                 * to complete the sign in process.
                 *
                 * @param captchaType Whether the user should solve the default captcha or Google's reCaptcha
                 * @param bitmap      If the default captcha is to be solved, pass the captcha bitmap image
                 * @param webView     If Google's reCaptcha is to be solved, pass the WebView that is being used
                 */
                @Override
                public void onRequestCaptcha(int captchaType, Bitmap bitmap, WebView webView) {
                    if (captchaType == VTOPService.CAPTCHA_DEFAULT) {
                        if (trySolveCaptchaAutomatically(bitmap)) {
                            return;
                        }

                        showCaptchaDialog(bitmap);
                    } else {
                        DisplayMetrics displayMetrics = context.getResources().getDisplayMetrics();

                        float pixelDensity = displayMetrics.density;
                        float width = displayMetrics.widthPixels;
                        float scale = (width / pixelDensity - 80) / 300;

                        if (scale > 1) {
                            scale = 1;
                        }

                        webView.evaluateJavascript("(function() {" +
                                "var body = document.getElementsByTagName('body')[0];" +
                                "body.style.backgroundColor = 'transparent';" +
                                "body.style.visibility = 'hidden';" +
                                "var children = body.children;" +
                                "for (var i = 0; i < children.length; ++i) {" +
                                "    children[i].style.display = 'none';" +
                                "}" +
                                "var captchaInterval = setInterval(function() {" +
                                "    var children = document.getElementsByTagName('body')[0].children;" +
                                "    var captcha = children[children.length - 1];" +
                                "    if (captcha.children.length >= 2) {" +
                                "        captcha.children[0].style.display = 'none';" +
                                "        captcha.children[1].style.transform = 'scale(" + scale + ")';" +
                                "        captcha.children[1].style.transformOrigin = '0 0';" +
                                "        captcha.style.display = 'block';" +
                                "        body.style.visibility = 'visible';" +
                                "        clearInterval(captchaInterval);" +
                                "    }" +
                                "}, 500);" +
                                "})();", value -> {
                            reCaptchaDialogFragment = new ReCaptchaDialogFragment(webView, () -> {
                                try {
                                    vtopService.endService(false);
                                } catch (Exception ignored) {
                                }
                            });

                            FragmentManager fragmentManager = ((FragmentActivity) context).getSupportFragmentManager();

                            if (!fragmentManager.isDestroyed()) {
                                fragmentManager
                                        .beginTransaction()
                                        .setTransition(FragmentTransaction.TRANSIT_FRAGMENT_OPEN)
                                        .add(android.R.id.content, reCaptchaDialogFragment).addToBackStack(null).commitAllowingStateLoss();
                            }
                        });
                    }
                }

                /**
                 * When the Google reCaptcha has been solved correctly, this function
                 * is called so that the reCaptcha dialog can be safely dismissed.
                 */
                @Override
                public void onCaptchaComplete() {
                    if (captchaDialog != null) {
                        captchaDialog.dismiss();
                    }

                    if (reCaptchaDialogFragment != null) {
                        reCaptchaDialogFragment.dismissAllowingStateLoss();
                    }
                }

                /**
                 * This function updates the semester choices and starts the sync
                 * with the saved semester, or the first available one.
                 *
                 * @param semesters The list of available semesters
                 */
                @Override
                public void onRequestSemester(String[] semesters) {
                    String semester = sharedPreferences.getString("semester", null);
                    boolean semesterAvailable = false;
                    JSONArray semesterOptions = new JSONArray();

                    for (String availableSemester : semesters) {
                        semesterOptions.put(availableSemester);
                        if (availableSemester.equals(semester)) {
                            semesterAvailable = true;
                        }
                    }

                    if (!semesterAvailable) {
                        semester = semesters[0];
                    }

                    sharedPreferences.edit()
                            .putString("semesterOptions", semesterOptions.toString())
                            .putString("semester", semester)
                            .apply();

                    initiator.onSemestersUpdated();
                    vtopService.setSemester(semester);
                }

                @Override
                public void onServiceEnd() {
                    autoCaptchaAttempts = 0;

                    if (captchaDialog != null) {
                        captchaDialog.dismiss();
                    }

                    if (reCaptchaDialogFragment != null) {
                        reCaptchaDialogFragment.dismissAllowingStateLoss();
                    }

                    initiator.onLoading(false);
                }

                @Override
                public void onForceSignOut() {
                    initiator.onForceSignOut();
                }

                @Override
                public void onComplete() {
                    initiator.onComplete();
                }

                @Override
                public void onAcademicCalendarResult(JSONObject result) {
                    if (academicCalendarCallback != null) {
                        try {
                            academicCalendarCallback.onAcademicCalendarResult(result);
                        } catch (Exception ignored) {
                        }
                    }
                }

                @Override
                public void onGradeHistoryResult(JSONObject result) {
                    if (gradeHistoryCallback != null) {
                        try {
                            gradeHistoryCallback.onGradeHistoryResult(result);
                        } catch (Exception ignored) {
                        }
                    }
                }
            });
        }

        @Override
        public void onServiceDisconnected(ComponentName componentName) {
            isBound = false;
            vtopService = null;
            initiator.onLoading(false);
        }
    };

    /**
     * Tries to solve an image captcha automatically using the pre-trained image solver model.
     * Falls back to manual entry if solving fails or too many attempts were made.
     */
    private boolean trySolveCaptchaAutomatically(Bitmap captchaImage) {
        if (captchaImage == null || vtopService == null) {
            return false;
        }

        if (autoCaptchaAttempts >= MAX_AUTO_CAPTCHA_ATTEMPTS) {
            return false;
        }

        try {
            ImageSolver imageSolver = ImageSolver.getInstance(context);
            String solvedCaptcha = imageSolver.solve(captchaImage).trim();

            if (solvedCaptcha.length() != CaptchaSolverCore.NUM_CHARACTERS || solvedCaptcha.indexOf('?') >= 0) {
                return false;
            }

            ++autoCaptchaAttempts;
            vtopService.signIn(solvedCaptcha);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Function to ask the user to type the captcha shown in an image.
     */
    private void showCaptchaDialog(Bitmap bitmap) {
        View captchaLayout = ((Activity) context).getLayoutInflater().inflate(R.layout.layout_dialog_captcha_default, null);
        ImageView captchaImage = captchaLayout.findViewById(R.id.image_view_captcha);
        captchaImage.setImageBitmap(bitmap);

        captchaDialog = new MaterialAlertDialogBuilder(context)
                .setNegativeButton(R.string.cancel, (dialogInterface, i) -> dialogInterface.cancel())
                .setOnCancelListener(dialogInterface -> {
                    try {
                        vtopService.endService(false);
                    } catch (Exception ignored) {
                    }
                })
                .setTitle(R.string.solve_captcha)
                .setPositiveButton(R.string.submit, (dialogInterface, i) -> {
                    TextView captchaText = captchaLayout.findViewById(R.id.edit_text_captcha);
                    vtopService.signIn(captchaText.getText().toString());
                })
                .setView(captchaLayout)
                .create();

        Drawable background = Objects.requireNonNull(captchaDialog.getWindow()).getDecorView().getBackground();
        if (background instanceof InsetDrawable) {
            background = ((InsetDrawable) background).getDrawable();

            if (background instanceof MaterialShapeDrawable && ((MaterialShapeDrawable) background).getFillColor() != null) {
                // Getting the color and elevation of the dialog background
                int backgroundColor = Objects.requireNonNull(((MaterialShapeDrawable) background).getFillColor()).getDefaultColor();
                float[] colorMatrix = {
                        0, 0, 0, 0, 255,    // red
                        0, 0, 0, 0, 255,    // green
                        0, 0, 0, 0, 255,    // blue
                        0, 0, 0, 1, 0,      // alpha
                };

                // Updating the color matrix based on the application theme
                int appearance = SettingsRepository.getSystemTheme(context);
                if (appearance == SettingsRepository.THEME_SYSTEM_NIGHT) {
                    colorMatrix[0] = (Color.red(backgroundColor) - 255f) / 255f;
                    colorMatrix[6] = (Color.green(backgroundColor) - 255f) / 255f;
                    colorMatrix[12] = (Color.blue(backgroundColor) - 255f) / 255f;
                } else {
                    colorMatrix[0] = Color.red(backgroundColor) / 255f;
                    colorMatrix[6] = Color.green(backgroundColor) / 255f;
                    colorMatrix[12] = Color.blue(backgroundColor) / 255f;

                    colorMatrix[4] = 0;
                    colorMatrix[9] = 0;
                    colorMatrix[14] = 0;
                }

                // Updating the captcha image colors and adding the overlay
                captchaImage.setColorFilter(new ColorMatrixColorFilter(colorMatrix));
            }
        }

        captchaDialog.setCanceledOnTouchOutside(false);
        captchaDialog.show();
        if (captchaDialog instanceof androidx.appcompat.app.AlertDialog) {
            LiquidGlassAppearance.applyToDialog(context, (androidx.appcompat.app.AlertDialog) captchaDialog);
        }
    }

    public VTOPHelper(Context context, Initiator initiator) {
        this.vtopServiceIntent = new Intent(context, VTOPService.class);
        this.context = context;
        this.initiator = initiator;
        this.sharedPreferences = SettingsRepository.getSharedPreferences(context.getApplicationContext());
    }

    public void start() {
        this.autoCaptchaAttempts = 0;
        this.vtopServiceIntent.removeExtra(VTOPService.EXTRA_FAST_SYNC_ITEMS);
        this.vtopServiceIntent.removeExtra(VTOPService.EXTRA_ACADEMIC_CALENDAR);
        this.initiator.onLoading(true);
        ContextCompat.startForegroundService(this.context, this.vtopServiceIntent);
    }

    /**
     * Start a grade history scan. If semesterId is null/empty, only available semesters are returned.
     */
    public void startGradeHistory(@Nullable String semesterId, @Nullable String semesterName, GradeHistoryCallback callback) {
        this.autoCaptchaAttempts = 0;
        this.gradeHistoryCallback = callback;
        this.initiator.onLoading(true);

        this.vtopServiceIntent.putExtra(VTOPService.EXTRA_GRADE_HISTORY, true);
        if (semesterId != null && !semesterId.isEmpty()) {
            this.vtopServiceIntent.putExtra(VTOPService.EXTRA_GRADE_HISTORY_SEMESTER, semesterId);
        } else {
            this.vtopServiceIntent.removeExtra(VTOPService.EXTRA_GRADE_HISTORY_SEMESTER);
        }
        if (semesterName != null && !semesterName.isEmpty()) {
            this.vtopServiceIntent.putExtra(VTOPService.EXTRA_GRADE_HISTORY_SEMESTER_NAME, semesterName);
        } else {
            this.vtopServiceIntent.removeExtra(VTOPService.EXTRA_GRADE_HISTORY_SEMESTER_NAME);
        }

        ContextCompat.startForegroundService(this.context, this.vtopServiceIntent);
    }

    /**
     * Start a per-item fast sync. Items are VTOPService.SYNC_* constants (comma separated);
     * prerequisites are bundled silently inside the service.
     */
    public void startFastSync(String items) {
        this.autoCaptchaAttempts = 0;
        this.initiator.onLoading(true);
        this.vtopServiceIntent.removeExtra(VTOPService.EXTRA_GRADE_HISTORY);
        this.vtopServiceIntent.removeExtra(VTOPService.EXTRA_ACADEMIC_CALENDAR);
        this.vtopServiceIntent.putExtra(VTOPService.EXTRA_FAST_SYNC_ITEMS, items);
        ContextCompat.startForegroundService(this.context, this.vtopServiceIntent);
    }

    /** Start an on-demand Academic Calendar scrape (all months, General group). */
    public void startAcademicCalendar(AcademicCalendarCallback callback) {
        this.autoCaptchaAttempts = 0;
        this.academicCalendarCallback = callback;
        this.initiator.onLoading(true);
        this.vtopServiceIntent.removeExtra(VTOPService.EXTRA_GRADE_HISTORY);
        this.vtopServiceIntent.removeExtra(VTOPService.EXTRA_FAST_SYNC_ITEMS);
        this.vtopServiceIntent.putExtra(VTOPService.EXTRA_ACADEMIC_CALENDAR, true);
        ContextCompat.startForegroundService(this.context, this.vtopServiceIntent);
    }

    public void bind() {
        this.context.bindService(this.vtopServiceIntent, this.serviceConnection, 0);
    }

    public void unbind() {
        if (this.captchaDialog != null) {
            this.captchaDialog.cancel();
        }

        if (this.reCaptchaDialogFragment != null) {
            this.reCaptchaDialogFragment.dismissAllowingStateLoss();
        }

        if (this.isBound) {
            if (this.vtopService != null) {
                this.vtopService.clearCallback();
                this.vtopService.endService(false);
            }

            this.context.unbindService(serviceConnection);
            this.initiator.onLoading(false);
            this.isBound = false;
        }
    }

    public boolean isBound() {
        return this.isBound;
    }

    public interface Initiator {
        void onLoading(boolean isLoading);

        void onForceSignOut();

        void onSemestersUpdated();

        void onComplete();
    }

    public interface GradeHistoryCallback {
        void onGradeHistoryResult(JSONObject result);
    }

    public interface AcademicCalendarCallback {
        void onAcademicCalendarResult(JSONObject result);
    }
}
