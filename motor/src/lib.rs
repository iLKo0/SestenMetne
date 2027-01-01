//! Android köprüsü: Motor.kt <-> tinyasr. Uygulama motoru yalnızca bu birkaç işlevle tanır.
//!
//! Tutamaçlar (jlong) Box işaretçileridir; Kotlin tarafı her birini tek iş parçacığından kullanır
//! ve bir kez kapatır. Bellekte tek model durur; değişince eskisi, onu kullanan son oturumla birlikte silinir.
mod altyazi;
mod bagli;

use jni::JNIEnv;
use jni::objects::{JClass, JFloatArray, JString};
use jni::sys::{jboolean, jint, jlong, jstring};
use serde_json::json;
use std::panic::{AssertUnwindSafe, catch_unwind};
use std::sync::{Arc, Mutex};
use bagli::Bagli;
use tinyasr::{Event, Models, Session, Transcription, Word};

const HIZ: f32 = tinyasr::SAMPLE_RATE as f32;
/// Yüklü model ve onu belirleyenler. Dil burada yoktur: aynı paketin dilleri arasında geçiş yeniden yüklemez.
struct Yuklu {
    klasor: String,
    dosya: String,
    cekirdek: jint,
    model: Arc<Models>,
}
static MODEL: Mutex<Option<Yuklu>> = Mutex::new(None);

/// `bosluksuz`: dil sözcük arasına boşluk koymaz ([`altyazi::bosluksuz_dil_mi`]).
struct Canli {
    oturum: Bagli<Session<'static>, Models>,
    kelimeler: Vec<Word>,
    /// Paragrafsız, yalnızca sona eklenen kesin kelimeler (sesli klavye için).
    duz: Vec<Word>,
    ornek: usize,
    bosluksuz: bool,
}

struct Dosya {
    ceviri: Bagli<Transcription<'static>, Models>,
    kelimeler: Vec<Word>,
    ornek: usize,
    bosluksuz: bool,
}

/// Hata ve panikleri Java istisnasına çevirir.
fn koru<T>(env: &mut JNIEnv, yedek: T, f: impl FnOnce(&mut JNIEnv) -> Result<T, String>) -> T {
    let r = catch_unwind(AssertUnwindSafe(|| f(env))).unwrap_or_else(|_| Err("Motor beklenmedik şekilde durdu".into()));
    r.unwrap_or_else(|e| {
        if !env.exception_check().unwrap_or(false) {
            let _ = env.throw_new("java/lang/IllegalStateException", e);
        }
        yedek
    })
}

fn ses(env: &mut JNIEnv, dizi: &JFloatArray, n: jint) -> Result<Vec<f32>, String> {
    let mut v = vec![0f32; n.max(0) as usize];
    env.get_float_array_region(dizi, 0, &mut v).map_err(|e| e.to_string())?;
    Ok(v)
}

fn yazi(env: &mut JNIEnv, v: serde_json::Value) -> Result<jstring, String> {
    env.new_string(v.to_string()).map(|s| s.into_raw()).map_err(|e| e.to_string())
}

/// Çağıran iş parçacığını en hızlı `n` çekirdeğe bağlar; motorun yardımcıları bunu devralır.
/// Çekirdek bilgisi okunamazsa ya da sistem izin vermezse seçim Android'e kalır.
fn cekirdege_bagla(n: usize) {
    let c = (0..64)
        .map_while(|i| std::fs::read_to_string(format!("/sys/devices/system/cpu/cpu{i}/cpu_capacity")).ok().map(|s| (s, i)))
        .map(|(s, i)| (s.trim().parse().unwrap_or(0), i))
        .collect();
    bagla(c, n);
}

/// `c`: her çekirdeğin gücü ve sırası.
fn bagla(mut c: Vec<(u32, usize)>, n: usize) {
    if c.is_empty() {
        return;
    }
    // Hepsi istense de bağlanır: aynı iş parçacığı önceki, daha küçük bir seçime bağlı kalmış olabilir.
    let n = n.min(c.len());
    c.sort_by(|a, b| b.cmp(a));
    unsafe {
        let mut kume: libc::cpu_set_t = std::mem::zeroed();
        for (_, i) in &c[..n] {
            libc::CPU_SET(*i, &mut kume);
        }
        libc::sched_setaffinity(0, size_of::<libc::cpu_set_t>(), &kume);
    }
}

fn dizge(env: &mut JNIEnv, s: &JString) -> Result<String, String> {
    env.get_string(s).map(|s| s.into()).map_err(|e| e.to_string())
}

/// `klasor`: ses algılama ve paragraf modellerinin yeri; `dosya`: dil paketinin (.tzf) yolu.
fn model_oku(klasor: &str, dosya: &str, n: jint) -> Result<Models, String> {
    let mut m = Models::load_file(dosya, format!("{klasor}/silero_vad.onnx"))?;
    m.set_para_file(Some(std::path::Path::new(&format!("{klasor}/tinypar.tpar"))))?;
    m.set_threads(n.max(1) as usize);
    Ok(m)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_tr_sestenmetne_Motor_yukle(mut env: JNIEnv, _: JClass, klasor: JString, model: JString, cekirdek: jint) {
    koru(&mut env, (), |env| {
        let (klasor, dosya) = (dizge(env, &klasor)?, dizge(env, &model)?);
        let mut kilit = MODEL.lock().map_err(|e| e.to_string())?;
        if kilit.as_ref().is_some_and(|y| y.klasor == klasor && y.dosya == dosya && y.cekirdek == cekirdek) {
            return Ok(());
        }
        // Eskisi önce bırakılır ki iki model aynı anda yer kaplamasın; açık oturumların kendi kopyası vardır.
        *kilit = None;
        let model = Arc::new(model_oku(&klasor, &dosya, cekirdek)?);
        *kilit = Some(Yuklu { klasor, dosya, cekirdek, model });
        Ok(())
    })
}

/// Örneği `cekirdek` çekirdekle çevirir, geçen süreyi (ms) döndürür. Örnek Türkçedir; başka dilde söz çıkmayabilir.
#[unsafe(no_mangle)]
pub extern "system" fn Java_tr_sestenmetne_Motor_olc(mut env: JNIEnv, _: JClass, klasor: JString, model: JString, dil: JString, dizi: JFloatArray, n: jint, cekirdek: jint) -> jint {
    koru(&mut env, 0, |env| {
        let pcm = ses(env, &dizi, n)?;
        let dil = dizge(env, &dil)?;
        let m = model_oku(&dizge(env, &klasor)?, &dizge(env, &model)?, cekirdek)?;
        cekirdege_bagla(cekirdek.max(1) as usize);
        // Isınma: işlemci hızlansın, yardımcılar başlasın.
        let cevir = |pcm: &[f32]| -> Result<(), String> {
            let mut t = Transcription::new(&m, &dil, tinyasr::DEFAULT_BEAM)?;
            t.push(pcm);
            t.finish();
            t.for_each(drop);
            Ok(())
        };
        cevir(&pcm[..pcm.len().min(16000 * 8)])?;
        let bas = std::time::Instant::now();
        cevir(&pcm)?;
        Ok(bas.elapsed().as_millis() as jint)
    })
}

fn model() -> Result<Arc<Models>, String> {
    let kilit = MODEL.lock().map_err(|e| e.to_string())?;
    let y = kilit.as_ref().ok_or("Model yüklü değil")?;
    cekirdege_bagla(y.cekirdek.max(1) as usize);
    Ok(y.model.clone())
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_tr_sestenmetne_Motor_canliAc(mut env: JNIEnv, _: JClass, dil: JString) -> jlong {
    koru(&mut env, 0, |env| {
        let dil = dizge(env, &dil)?;
        let oturum = Bagli::yeni(model()?, |m| Session::new(m, &dil, Default::default()))?;
        Ok(Box::into_raw(Box::new(Canli { oturum, kelimeler: vec![], duz: vec![], ornek: 0, bosluksuz: altyazi::bosluksuz_dil_mi(&dil) })) as jlong)
    })
}

/// {"metin", "duz", "duzBitisik", "gecici"?, "bitisik", "srt"? (bitince)}
/// `duzBitisik`: kesin metin alandaki yazıya, `bitisik`: geçici metin kendinden öncekine boşluksuz bağlanır.
#[unsafe(no_mangle)]
pub extern "system" fn Java_tr_sestenmetne_Motor_canliVer(mut env: JNIEnv, _: JClass, t: jlong, dizi: JFloatArray, n: jint, bitir: jboolean) -> jstring {
    koru(&mut env, std::ptr::null_mut(), |env| {
        let pcm = ses(env, &dizi, n)?;
        let c = unsafe { (t as *mut Canli).as_mut() }.ok_or("Kayıt kapalı")?;
        c.ornek += pcm.len();
        let mut olaylar = c.oturum.push(&pcm);
        if bitir != 0 {
            olaylar.extend(c.oturum.finish());
        }
        let mut gecici = None;
        let mut bitisik = false;
        for o in olaylar {
            match o {
                Event::Commit(w) => {
                    altyazi::parca_ekle(c.bosluksuz, &mut c.duz, w.iter().filter(|k| !k.text.trim().is_empty()).cloned());
                    altyazi::parca_ekle(c.bosluksuz, &mut c.kelimeler, w);
                }
                Event::Replace(mut w) => {
                    altyazi::baglari_tasi(&c.kelimeler, &mut w);
                    c.kelimeler = w;
                }
                Event::Partial { mut open, tail } => {
                    altyazi::parca_ekle(c.bosluksuz, &mut open, tail);
                    bitisik = open.iter().find(|k| !k.text.trim().is_empty()).is_some_and(|k| altyazi::bitisik(c.bosluksuz, c.duz.last(), k));
                    gecici = Some(altyazi::metin(&open));
                }
                Event::Eou { .. } => {}
            }
        }
        let mut v = json!({"metin": altyazi::metin(&c.kelimeler), "duz": altyazi::metin(&c.duz),
            "duzBitisik": c.duz.first().is_some_and(|k| altyazi::bitisik(c.bosluksuz, None, k)), "bitisik": bitisik});
        if let Some(g) = gecici {
            v["gecici"] = g.into();
        }
        if bitir != 0 {
            v["srt"] = altyazi::srt(c.bosluksuz, &c.kelimeler, c.ornek as f32 / HIZ).into();
        }
        yazi(env, v)
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_tr_sestenmetne_Motor_canliKapat(_: JNIEnv, _: JClass, t: jlong) {
    if t != 0 {
        drop(unsafe { Box::from_raw(t as *mut Canli) });
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_tr_sestenmetne_Motor_dosyaAc(mut env: JNIEnv, _: JClass, dil: JString) -> jlong {
    koru(&mut env, 0, |env| {
        let dil = dizge(env, &dil)?;
        let ceviri = Bagli::yeni(model()?, |m| Transcription::new(m, &dil, tinyasr::DEFAULT_BEAM))?;
        Ok(Box::into_raw(Box::new(Dosya { ceviri, kelimeler: vec![], ornek: 0, bosluksuz: altyazi::bosluksuz_dil_mi(&dil) })) as jlong)
    })
}

/// {"metin", "srt"? (bitince)}
#[unsafe(no_mangle)]
pub extern "system" fn Java_tr_sestenmetne_Motor_dosyaVer(mut env: JNIEnv, _: JClass, t: jlong, dizi: JFloatArray, n: jint, bitir: jboolean) -> jstring {
    koru(&mut env, std::ptr::null_mut(), |env| {
        let pcm = ses(env, &dizi, n)?;
        let d = unsafe { (t as *mut Dosya).as_mut() }.ok_or("Dosya kapalı")?;
        d.ornek += pcm.len();
        d.ceviri.push(&pcm);
        if bitir != 0 {
            d.ceviri.finish();
        }
        while let Some(k) = d.ceviri.next() {
            altyazi::parca_ekle(d.bosluksuz, &mut d.kelimeler, k);
        }
        let mut v = json!({"metin": altyazi::metin(&d.kelimeler)});
        if bitir != 0 {
            v["srt"] = altyazi::srt(d.bosluksuz, &d.kelimeler, d.ornek as f32 / HIZ).into();
        }
        yazi(env, v)
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_tr_sestenmetne_Motor_dosyaKapat(_: JNIEnv, _: JClass, t: jlong) {
    if t != 0 {
        drop(unsafe { Box::from_raw(t as *mut Dosya) });
    }
}

#[cfg(test)]
mod testler {
    use super::bagla;

    /// Bu iş parçacığının çalışabildiği çekirdekler.
    fn izinli() -> Vec<usize> {
        unsafe {
            let mut kume: libc::cpu_set_t = std::mem::zeroed();
            assert_eq!(libc::sched_getaffinity(0, size_of::<libc::cpu_set_t>(), &mut kume), 0);
            (0..libc::CPU_SETSIZE as usize).filter(|i| libc::CPU_ISSET(*i, &kume)).collect()
        }
    }

    /// Hız testi 1, 2, 4 diye aynı iş parçacığında ilerler: 4 çekirdekli telefonda 4, 2'nin çekirdekleriyle ölçülmemeli.
    #[test]
    fn butun_cekirdekler_istenince_onceki_bag_kalkar() {
        let hepsi = izinli();
        assert!(hepsi.len() > 1, "bu test birden çok çekirdek ister");
        let c: Vec<(u32, usize)> = hepsi.iter().map(|i| (*i as u32, *i)).collect();
        bagla(c.clone(), 1);
        assert_eq!(izinli(), hepsi[hepsi.len() - 1..]);
        bagla(c.clone(), hepsi.len());
        assert_eq!(izinli(), hepsi);
        bagla(c.clone(), 1);
        bagla(c, hepsi.len() + 1);
        assert_eq!(izinli(), hepsi);
    }
}
