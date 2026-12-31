package tr.sestenmetne;

import android.app.Activity;
import android.os.Bundle;
import android.widget.EditText;
import android.widget.FrameLayout;

/** Başka uygulama yerine geçen yazı alanı. Kendi sürecinde Kotlin kitaplığı olmadığı için Java'dır. */
public class AlanEkrani extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        FrameLayout kok = new FrameLayout(this);
        int bosluk = (int) (60 * getResources().getDisplayMetrics().density);
        kok.setPadding(bosluk, bosluk, bosluk, 0);
        kok.addView(new EditText(this), new FrameLayout.LayoutParams(-1, -2));
        setContentView(kok);
    }
}
