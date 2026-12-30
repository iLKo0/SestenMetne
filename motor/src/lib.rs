//! Android köprüsü: Motor.kt <-> tinyasr. Uygulama motoru yalnızca bu birkaç işlevle tanır.
//!
//! Tutamaçlar (jlong) Box işaretçileridir; Kotlin tarafı her birini tek iş parçacığından kullanır
//! ve bir kez kapatır. Model program kapanana dek bellekte kalır.
mod altyazi;

use jni::JNIEnv;
use jni::objects::{JClass, JFloatArray, JString};
use jni::sys::{jboolean, jint, jlong, jstring};
use serde_json::json;
use std::panic::{AssertUnwindSafe, catch_unwind};
use std::sync::Mutex;
use tinyasr::{Event, Models, Session, Transcription, Word};

const HIZ: f32 = tinyasr::SAMPLE_RATE as f32;
/// Model ve kullandığı çekirdek sayısı.
static MODEL: Mutex<Option<(&'static Models, jint)>> = Mutex::new(None);

struct Canli {
    oturum: Session<'static>,
    kelimeler: Vec<Word>,
    /// Paragrafsız, yalnızca sona eklenen kesin kelimeler (sesli klavye için).
    duz: Vec<Word>,
    ornek: usize,
}

struct Dosya {
    ceviri: Transcription<'static>,
    kelimeler: Vec<Word>,
    ornek: usize,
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
    let mut c: Vec<(u32, usize)> = (0..64)
        .map_while(|i| std::fs::read_to_string(format!("/sys/devices/system/cpu/cpu{i}/cpu_capacity")).ok().map(|s| (s, i)))
        .map(|(s, i)| (s.trim().parse().unwrap_or(0), i))
        .collect();
    if c.len() <= n {
        return;
    }
    c.sort_by(|a, b| b.cmp(a));
    unsafe {
        let mut kume: libc::cpu_set_t = std::mem::zeroed();
        for (_, i) in &c[..n] {
            libc::CPU_SET(*i, &mut kume);
        }
        libc::sched_setaffinity(0, size_of::<libc::cpu_set_t>(), &kume);
    }
}

fn model_oku(env: &mut JNIEnv, klasor: &JString, n: jint) -> Result<Models, String> {
    let k: String = env.get_string(klasor).map_err(|e| e.to_string())?.into();
    let mut m = Models::load_file(format!("{k}/tr-az.tzf"), format!("{k}/silero_vad.onnx"))?;
    m.set_para_file(Some(std::path::Path::new(&format!("{k}/tinypar.tpar"))))?;
    m.set_threads(n.max(1) as usize);
    Ok(m)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_tr_sestenmetne_Motor_yukle(mut env: JNIEnv, _: JClass, klasor: JString, cekirdek: jint) {
    koru(&mut env, (), |env| {
        let mut kilit = MODEL.lock().map_err(|e| e.to_string())?;
        if kilit.is_some_and(|(_, n)| n == cekirdek) {
            return Ok(());
        }
        // Açık oturumlar eski modeli kullanıyor olabilir; bırakılmaz (yalnızca ayar değişince olur).
        *kilit = Some((Box::leak(Box::new(model_oku(env, &klasor, cekirdek)?)), cekirdek));
        Ok(())
    })
}

/// Örneği `cekirdek` çekirdekle çevirir, geçen süreyi (ms) döndürür.
#[unsafe(no_mangle)]
pub extern "system" fn Java_tr_sestenmetne_Motor_olc(mut env: JNIEnv, _: JClass, klasor: JString, dizi: JFloatArray, n: jint, cekirdek: jint) -> jint {
    koru(&mut env, 0, |env| {
        let pcm = ses(env, &dizi, n)?;
        let m = model_oku(env, &klasor, cekirdek)?;
        cekirdege_bagla(cekirdek.max(1) as usize);
        // Isınma: işlemci hızlansın, yardımcılar başlasın.
        let cevir = |pcm: &[f32]| -> Result<usize, String> {
            let mut t = Transcription::new(&m, "tr", tinyasr::DEFAULT_BEAM)?;
            t.push(pcm);
            t.finish();
            Ok(t.map(|k| k.len()).sum())
        };
        cevir(&pcm[..pcm.len().min(16000 * 8)])?;
        let bas = std::time::Instant::now();
        if cevir(&pcm)? == 0 {
            return Err("Hız testi sonuç üretmedi".into());
        }
        Ok(bas.elapsed().as_millis() as jint)
    })
}

fn model() -> Result<&'static Models, String> {
    let (m, n) = MODEL.lock().map_err(|e| e.to_string())?.ok_or("Model yüklü değil")?;
    cekirdege_bagla(n.max(1) as usize);
    Ok(m)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_tr_sestenmetne_Motor_canliAc(mut env: JNIEnv, _: JClass) -> jlong {
    koru(&mut env, 0, |_| {
        let oturum = Session::new(model()?, "tr", Default::default())?;
        Ok(Box::into_raw(Box::new(Canli { oturum, kelimeler: vec![], duz: vec![], ornek: 0 })) as jlong)
    })
}

/// {"metin", "duz", "gecici"?, "srt"? (bitince)}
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
        for o in olaylar {
            match o {
                Event::Commit(w) => {
                    c.duz.extend(w.iter().filter(|k| !k.text.trim().is_empty()).cloned());
                    c.kelimeler.extend(w);
                }
                Event::Replace(w) => c.kelimeler = w,
                Event::Partial { mut open, tail } => {
                    open.extend(tail);
                    gecici = Some(altyazi::metin(&open));
                }
                Event::Eou { .. } => {}
            }
        }
        let mut v = json!({"metin": altyazi::metin(&c.kelimeler), "duz": altyazi::metin(&c.duz)});
        if let Some(g) = gecici {
            v["gecici"] = g.into();
        }
        if bitir != 0 {
            v["srt"] = altyazi::srt(&c.kelimeler, c.ornek as f32 / HIZ).into();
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
pub extern "system" fn Java_tr_sestenmetne_Motor_dosyaAc(mut env: JNIEnv, _: JClass) -> jlong {
    koru(&mut env, 0, |_| {
        let ceviri = Transcription::new(model()?, "tr", tinyasr::DEFAULT_BEAM)?;
        Ok(Box::into_raw(Box::new(Dosya { ceviri, kelimeler: vec![], ornek: 0 })) as jlong)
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
            d.kelimeler.extend(k);
        }
        let mut v = json!({"metin": altyazi::metin(&d.kelimeler)});
        if bitir != 0 {
            v["srt"] = altyazi::srt(&d.kelimeler, d.ornek as f32 / HIZ).into();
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
