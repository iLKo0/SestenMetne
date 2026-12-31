//! Kelimelerden düz metin ve SRT altyazı üretir.
use tinyasr::Word;

const SATIR: usize = 42;
const EN_COK_HARF: usize = SATIR * 2;
const EN_COK_SANIYE: f32 = 6.0;
const EN_COK_BOSLUK: f32 = 1.5;

/// Kelimeleri birleştirir; paragraf işaretleri ("\n") korunur.
pub fn metin(kelimeler: &[Word]) -> String {
    let mut s = String::new();
    for k in kelimeler {
        if !s.is_empty() && !k.join && !s.ends_with('\n') && !k.text.starts_with('\n') {
            s.push(' ');
        }
        s.push_str(&k.text);
    }
    s
}

fn zaman(sn: f32) -> String {
    let ms = (sn.max(0.0) as f64 * 1000.0).round() as u64;
    format!("{:02}:{:02}:{:02},{:03}", ms / 3_600_000, ms / 60_000 % 60, ms / 1000 % 60, ms % 1000)
}

/// Uzun altyazıyı ortasına en yakın boşluktan iki satıra böler.
fn iki_satir(s: &str) -> String {
    let n = s.chars().count();
    if n <= SATIR {
        return s.into();
    }
    let orta = s.char_indices().enumerate().filter(|(_, (_, c))| *c == ' ').min_by_key(|(i, _)| i.abs_diff(n / 2));
    match orta {
        Some((_, (b, _))) => format!("{}\n{}", &s[..b], &s[b + 1..]),
        None => s.into(),
    }
}

pub fn srt(kelimeler: &[Word], sure: f32) -> String {
    let mut parcalar: Vec<Vec<Word>> = vec![];
    let mut simdiki: Vec<Word> = vec![];
    for k in kelimeler.iter().filter(|k| !k.text.trim().is_empty()) {
        if let Some(son) = simdiki.last() {
            let cumle_bitti = son.text.ends_with(['.', '?', '!', '…', '。', '？', '！']);
            let harf = metin(&simdiki).chars().count() + 1 + k.text.chars().count();
            let uzun = harf > EN_COK_HARF || k.end - simdiki[0].start > EN_COK_SANIYE;
            if (cumle_bitti && !k.join) || k.start - son.end > EN_COK_BOSLUK || uzun {
                parcalar.push(std::mem::take(&mut simdiki));
            }
        }
        simdiki.push(k.clone());
    }
    if !simdiki.is_empty() {
        parcalar.push(simdiki);
    }

    let mut s = String::new();
    for (i, p) in parcalar.iter().enumerate() {
        let bas = p[0].start;
        // Çok kısa altyazı en az 1 sn görünsün ama sonrakine taşmasın.
        let sinir = parcalar.get(i + 1).map_or(sure, |n| n[0].start);
        let son = p.last().unwrap().end.max(bas + 1.0).min(sinir.max(bas + 0.1));
        s += &format!("{}\n{} --> {}\n{}\n\n", i + 1, zaman(bas), zaman(son), iki_satir(&metin(p)));
    }
    s
}

/// [`k`] öncekine (yoksa alandaki yazıya) boşluksuz mu bağlanır?
pub fn bitisik(_onceki: Option<&Word>, k: &Word) -> bool {
    k.join
}

#[cfg(test)]
mod testler {
    use super::*;
    fn k(text: &str, start: f32, end: f32) -> Word {
        Word { text: text.into(), start, end, join: false }
    }
    /// Çince gibi: harf başına bir birim, ilki dışında hepsi bitişik; harf başına 0,1 sn.
    fn birimler(s: &str) -> Vec<Word> {
        s.chars().enumerate().map(|(i, c)| Word { join: i > 0, ..k(&c.to_string(), i as f32 * 0.1, (i + 1) as f32 * 0.1) }).collect()
    }
    /// SRT'deki altyazıların satırları.
    fn satirlar(srt: &str) -> Vec<Vec<&str>> {
        srt.split_terminator("\n\n").map(|p| p.lines().skip(2).collect()).collect()
    }
    fn tasmaz(srt: &str) {
        for p in satirlar(srt) {
            assert!(p.len() <= 2 && p.iter().all(|s| s.chars().count() <= 21), "{p:?}");
        }
    }

    #[test]
    fn zaman_bicimi() {
        assert_eq!(zaman(3661.5), "01:01:01,500");
        assert_eq!(zaman(59.9996), "00:01:00,000");
    }

    #[test]
    fn cumle_sonunda_bolunur() {
        let s = srt(&[k("Merhaba.", 0.0, 0.5), k("Nasılsın?", 0.6, 1.2)], 5.0);
        assert_eq!(s, "1\n00:00:00,000 --> 00:00:00,600\nMerhaba.\n\n2\n00:00:00,600 --> 00:00:01,600\nNasılsın?\n\n");
    }

    #[test]
    fn hintce_urduca_cumle_sonu() {
        assert_eq!(satirlar(&srt(&[k("ठीक", 0.0, 0.4), k("है।", 0.4, 0.8), k("चलो", 0.9, 1.2)], 5.0)), [["ठीक है।"], ["चलो"]]);
        assert_eq!(satirlar(&srt(&[k("ٹھیک", 0.0, 0.4), k("ہے۔", 0.4, 0.8), k("چلو", 0.9, 1.2)], 5.0)), [["ٹھیک ہے۔"], ["چلو"]]);
    }

    #[test]
    fn arapca_soru_isareti() {
        assert_eq!(satirlar(&srt(&[k("كيف", 0.0, 0.4), k("حالك؟", 0.4, 0.8), k("بخير", 0.9, 1.2)], 5.0)), [["كيف حالك؟"], ["بخير"]]);
    }

    #[test]
    fn cince_satir_tasmaz() {
        let metin: String = "天地玄黄宇宙洪荒日月盈昃辰宿列张".chars().cycle().take(60).collect();
        let s = srt(&birimler(&metin)[..], 10.0);
        tasmaz(&s);
        assert_eq!(satirlar(&s).iter().map(|p| p.iter().map(|x| x.chars().count()).collect()).collect::<Vec<Vec<_>>>(), [vec![21, 21], vec![18]]);
        assert_eq!(satirlar(&s).concat().concat(), metin);
    }

    #[test]
    fn cince_noktalama_ve_latince() {
        // Cümle sonu bitişik yazılsa da böler.
        assert_eq!(satirlar(&srt(&birimler("你好。再见！"), 5.0)), [["你好。"], ["再见！"]]);
        // Satır noktalamayla başlamaz, Latin sözcük ortadan bölünmez.
        let mut w = birimler("天地玄黄宇宙洪荒日月盈昃辰宿列张寒来暑");
        w.push(Word { join: true, ..k("iPhone，", 2.0, 2.4) });
        w.push(Word { join: true, ..k("好", 2.4, 2.5) });
        let s = srt(&w, 5.0);
        tasmaz(&s);
        assert!(s.contains("iPhone，"), "{s}");
        assert!(satirlar(&s).concat().iter().all(|x| !x.starts_with('，')), "{s}");
    }

    /// Japonca, Kantonca, Tayca, Laoca ve Birmancada motor bütün bir öbeği tek kelime verir.
    #[test]
    fn uzun_bosluksuz_kelime_bolunur() {
        for parca in ["ありがとうございます", "ที่นี่มีน้ำผึ้งเก็บไว้ให้", "ຂ້ອຍບໍ່ຮູ້ວ່ານີ້", "မြန်မာနိုင်ငံကို", "ខ្ញុំស្រឡាញ់អ្នក"] {
            for ek in 0..3 {
                let metin = "ก".repeat(ek) + &parca.repeat(8);
                let s = srt(&[k(&metin, 0.0, 12.0)], 12.0);
                tasmaz(&s);
                let sat = satirlar(&s).concat();
                assert_eq!(sat.concat(), metin);
                for x in &sat {
                    let (ilk, son) = (x.chars().next().unwrap(), x.chars().last().unwrap());
                    assert!(!ek_isaret(ilk), "satır ek işaretle başlıyor: {x}");
                    assert!(!matches!(son, '\u{0E40}'..='\u{0E44}' | '\u{0EC0}'..='\u{0EC4}' | '\u{1039}' | '\u{17D2}'), "satır yarım hece ile bitiyor: {x}");
                }
                // Bölünen parçaların zamanı kelimenin içinde ve sıralıdır.
                assert!(s.starts_with("1\n00:00:00,000 --> ") && !s.contains("--> 00:00:12,1"), "{s}");
            }
        }
    }

    /// Testin kendi denetimi: önceki harfe binen işaretler.
    fn ek_isaret(c: char) -> bool {
        matches!(c, '\u{0E31}' | '\u{0E33}'..='\u{0E3A}' | '\u{0E47}'..='\u{0E4E}' | '\u{0EB1}' | '\u{0EB3}'..='\u{0EBC}' | '\u{0EC8}'..='\u{0ECE}'
            | '\u{102B}'..='\u{103E}' | '\u{17B6}'..='\u{17D3}')
    }

    #[test]
    fn tayca_oncelikle_boslukta_bolunur() {
        let s = srt(&[k("สวัสดีครับผมชื่อ", 0.0, 1.0), k("สมชายยินดีที่ได้รู้", 1.1, 2.0)], 5.0);
        assert_eq!(satirlar(&s), [["สวัสดีครับผมชื่อ", "สมชายยินดีที่ได้รู้"]]);
    }

    #[test]
    fn boslukla_yazilanlar_degismez() {
        // İçinde Çince bir ad geçen Türkçe cümle ve Korece eski 42 harflik satırı kullanır.
        for s in ["Bugün Pekin'e yani 北京 şehrine gidiyoruz.", "오늘은 날씨가 아주 좋아서 공원에 갔습니다 정말로요"] {
            let w: Vec<Word> = s.split(' ').enumerate().map(|(i, x)| k(x, i as f32 * 0.3, i as f32 * 0.3 + 0.3)).collect();
            assert_eq!(satirlar(&srt(&w, 9.0)), [[s]]);
        }
    }

    #[test]
    fn metin_cince_arasina_bosluk_koymaz() {
        let mut w = birimler("你好。");
        w.extend(birimler("今天"));
        w.push(k("iPhone", 1.0, 1.2));
        assert_eq!(metin(&w), "你好。今天 iPhone");
        assert_eq!(metin(&[k("สวัสดี", 0.0, 0.5), k("ครับ", 0.5, 1.0)]), "สวัสดี ครับ");
        assert_eq!(metin(&[k("안녕", 0.0, 0.5), k("하세요", 0.5, 1.0)]), "안녕 하세요");
    }

    #[test]
    fn bitisik_yazi() {
        // zh, yue, ja, th, lo, km, my
        for s in ["你好", "係啊", "はい", "ครับ", "ແລະ", "និង", "ဒီ", "“你好”", "カ"] {
            assert!(bitisik(None, &k(s, 0.0, 0.1)), "{s}");
            assert!(bitisik(Some(&k("Merhaba", 0.0, 0.1)), &k(s, 0.1, 0.2)), "{s}");
            assert!(bitisik(Some(&k(&format!("{s}.")[..], 0.0, 0.1)), &k("OK", 0.1, 0.2)), "{s}");
        }
        for s in ["Merhaba", "안녕", "हाँ", "نعم", "2026", "«Да»"] {
            assert!(!bitisik(None, &k(s, 0.0, 0.1)), "{s}");
            assert!(!bitisik(Some(&k("Selam.", 0.0, 0.1)), &k(s, 0.1, 0.2)), "{s}");
        }
        // Motor bitişik diyorsa bitişiktir.
        assert!(bitisik(Some(&k("a", 0.0, 0.1)), &Word { join: true, ..k("b", 0.1, 0.2) }));
    }

    #[test]
    fn paragraf_metinde_kalir_srtde_kalmaz() {
        let mut p = k("\n\n", 0.5, 0.5);
        p.join = true;
        let ws = [k("Bir.", 0.0, 0.5), p, k("İki.", 2.0, 2.5)];
        assert_eq!(metin(&ws), "Bir.\n\nİki.");
        assert!(srt(&ws, 3.0).contains("2\n00:00:02,000 --> 00:00:03,000\nİki."));
    }

    #[test]
    fn uzun_satir_turkce_harfte_bolunur() {
        let s = iki_satir("Şöyle ığdır çığlığı üstüne öğütülmüş bir cümle yazıyoruz işte");
        assert_eq!(s.lines().count(), 2);
    }

    #[test]
    fn bos_kayit() {
        assert_eq!(srt(&[], 10.0), "");
    }
}
