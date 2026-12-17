package tk.therealsuji.vtopchennai;

import android.app.Application;

import tk.therealsuji.vtopchennai.helpers.LiquidGlassAppearance;

public class VTOP extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        LiquidGlassAppearance.applyThemeMode(this);
    }
}
