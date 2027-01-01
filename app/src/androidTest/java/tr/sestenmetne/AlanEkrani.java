package tr.sestenmetne;

import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Başka uygulama yerine geçen iki yazı alanı ve ilkini şifre alanına çeviren düğme. Kendi sürecinde Kotlin kitaplığı olmadığı için Java'dır. */
public class AlanEkrani extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (getIntent().hasExtra("mesaj")) { mesajEkrani(); return; }
        if (getIntent().hasExtra("altTur")) altTurYaz(getIntent().getStringExtra("altTur"));
        LinearLayout kok = new LinearLayout(this);
        kok.setOrientation(LinearLayout.VERTICAL);
        int bosluk = (int) (60 * getResources().getDisplayMetrics().density);
        kok.setPadding(bosluk, bosluk, bosluk, 0);
        for (int k = 0; k < 2; k++) kok.addView(new EditText(this), new LinearLayout.LayoutParams(-1, -2));
        Button sifre = new Button(this);
        sifre.setText("Şifre yap"); sifre.setAllCaps(false);
        sifre.setOnClickListener(v -> ((EditText) kok.getChildAt(0)).setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD));
        kok.addView(sifre, new LinearLayout.LayoutParams(-1, -2));
        setContentView(kok);
    }

    /** [paket] klavyesinin ilk alt türünün numarasını günlüğe yazar; dumpsys bunu her sürümde göstermiyor. */
    private void altTurYaz(String paket) {
        for (InputMethodInfo k : getSystemService(InputMethodManager.class).getInputMethodList())
            if (k.getPackageName().equals(paket) && k.getSubtypeCount() > 0) Log.i("AltTur", "numara=" + k.getSubtypeAt(0).hashCode() + " dil=" + k.getSubtypeAt(0).getLanguageTag());
    }

    /** Tanıtım görüntüleri için sade bir mesajlaşma ekranı: gelen "mesaj" ve altında, "ipucu" yazılı yanıt alanı. */
    private void mesajEkrani() {
        LinearLayout kok = new LinearLayout(this);
        kok.setOrientation(LinearLayout.VERTICAL); kok.setGravity(Gravity.BOTTOM); kok.setBackgroundColor(0xffeef0ef);
        TextView mesaj = new TextView(this);
        mesaj.setText(getIntent().getStringExtra("mesaj")); mesaj.setTextSize(17); mesaj.setTextColor(0xff1b2420);
        mesaj.setPadding(dp(14), dp(10), dp(14), dp(10)); mesaj.setBackground(kutu(0xffffffff, 0xffffffff));
        LinearLayout.LayoutParams m = new LinearLayout.LayoutParams(-2, -2);
        m.setMargins(dp(14), 0, dp(60), dp(14)); kok.addView(mesaj, m);
        LinearLayout serit = new LinearLayout(this);
        serit.setBackgroundColor(0xffffffff); serit.setPadding(dp(10), dp(10), dp(10), dp(12));
        EditText alan = new EditText(this);
        alan.setHint(getIntent().getStringExtra("ipucu")); alan.setTextSize(17); alan.setTextColor(0xff1b2420); alan.setGravity(Gravity.TOP);
        alan.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        alan.setMinHeight(dp(100)); alan.setPadding(dp(16), dp(12), dp(48), dp(12)); alan.setBackground(kutu(0xffffffff, 0xff0b6b4f));
        serit.addView(alan, new LinearLayout.LayoutParams(-1, -2)); kok.addView(serit, new LinearLayout.LayoutParams(-1, -2));
        kok.setOnApplyWindowInsetsListener((View v, WindowInsets i) -> {
            v.setPadding(0, 0, 0, i.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.ime()).bottom);
            return WindowInsets.CONSUMED;
        });
        setContentView(kok);
    }

    private int dp(float n) { return (int) (n * getResources().getDisplayMetrics().density); }

    private GradientDrawable kutu(int ic, int cizgi) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(18)); g.setColor(ic); g.setStroke(dp(1.5f), cizgi);
        return g;
    }
}
