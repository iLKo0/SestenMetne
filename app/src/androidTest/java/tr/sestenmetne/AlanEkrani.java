package tr.sestenmetne;

import android.app.Activity;
import android.os.Bundle;
import android.text.InputType;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;

/** Başka uygulama yerine geçen iki yazı alanı ve ilkini şifre alanına çeviren düğme. Kendi sürecinde Kotlin kitaplığı olmadığı için Java'dır. */
public class AlanEkrani extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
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
}
