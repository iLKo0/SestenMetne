package tr.sestenmetne;

import android.app.Activity;
import android.os.Bundle;
import android.widget.EditText;
import android.widget.LinearLayout;

/** Başka uygulama yerine geçen iki yazı alanı. Kendi sürecinde Kotlin kitaplığı olmadığı için Java'dır. */
public class AlanEkrani extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout kok = new LinearLayout(this);
        kok.setOrientation(LinearLayout.VERTICAL);
        int bosluk = (int) (60 * getResources().getDisplayMetrics().density);
        kok.setPadding(bosluk, bosluk, bosluk, 0);
        for (int k = 0; k < 2; k++) kok.addView(new EditText(this), new LinearLayout.LayoutParams(-1, -2));
        setContentView(kok);
    }
}
