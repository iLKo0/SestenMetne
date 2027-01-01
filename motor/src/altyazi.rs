//! Kelimelerden düz metin ve SRT altyazı üretir.
use tinyasr::Word;

const SATIR: usize = 42;
const EN_COK_HARF: usize = SATIR * 2;
/// Boşluksuz yazılarda (Çince, Tayca gibi) bir satırdaki en çok harf.
const DAR_SATIR: usize = 21;
const EN_COK_SANIYE: f32 = 6.0;
const EN_COK_BOSLUK: f32 = 1.5;

/// Çin ve Japon yazısı ile noktalaması (Korece hariç: o boşluk kullanır).
fn cjk(c: char) -> bool {
    matches!(c, '\u{2E80}'..='\u{312F}' | '\u{31A0}'..='\u{9FFF}' | '\u{F900}'..='\u{FAFF}' | '\u{FE30}'..='\u{FE4F}' | '\u{FF00}'..='\u{FF9F}' | '\u{20000}'..='\u{3FFFF}')
}

/// Sözcük arasına boşluk konmayan yazılar: Çin, Japon, Tay, Lao, Birman, Kmer.
fn bosluksuz(c: char) -> bool {
    cjk(c) || matches!(c, '\u{0E00}'..='\u{0EFF}' | '\u{1000}'..='\u{109F}' | '\u{1780}'..='\u{17FF}')
}

/// Sözcük arasına boşluk konmayan diller. Motor bunu söylemez: ja, yue, th, lo ve my modellerinde birim ayarı yoktur.
pub fn bosluksuz_dil_mi(kod: &str) -> bool {
    let ana = kod.split(['-', '_']).next().unwrap_or(kod);
    ["zh", "yue", "ja", "th", "lo", "km", "my"].iter().any(|d| ana.eq_ignore_ascii_case(d))
}

/// Yeni gelen `k`, öncekine (yoksa alandaki yazıya) boşluksuz mu bağlanır? Motorun `join` bilgisi yalnızca aynı
/// parçanın içini anlatır. Boşluksuz dilde parçalar da bitişir; tek ayrıklık, değen iki harfin de boşluklu bir
/// yazıdan olmasıdır ("OK." + "Yes"). Rakam bitişir.
pub fn bitisik(bosluksuz_dil: bool, onceki: Option<&Word>, k: &Word) -> bool {
    let boslukluya_ait = |c: Option<char>| c.is_some_and(|c| c.is_alphabetic() && !bosluksuz(c));
    let harf = |c: &char| c.is_alphanumeric();
    let ayri = onceki.is_some_and(|o| boslukluya_ait(o.text.chars().rev().find(harf))) && boslukluya_ait(k.text.chars().find(harf));
    k.join || bosluksuz_dil && !ayri
}

/// Motorun verdiği yeni parçayı ekler. Motor her parçanın ilk kelimesini ayrı yazılır sayar; parçalar arasındaki
/// bağ burada kurulur.
pub fn parca_ekle(bosluksuz_dil: bool, hedef: &mut Vec<Word>, parca: impl IntoIterator<Item = Word>) {
    let bas = hedef.len();
    hedef.extend(parca);
    if bas > 0 && bas < hedef.len() {
        hedef[bas].join = bitisik(bosluksuz_dil, Some(&hedef[bas - 1]), &hedef[bas]);
    }
}

/// Kayıt bitince motor bütün kelimeleri paragraflara ayrılmış olarak yeniden verir ama [`parca_ekle`]nin kurduğu
/// bağları bilmez; bağlar `eski`den taşınır.
pub fn baglari_tasi(eski: &[Word], yeni: &mut [Word]) {
    let paragraf = |k: &Word| k.text.trim().is_empty();
    for (e, y) in eski.iter().filter(|k| !paragraf(k)).zip(yeni.iter_mut().filter(|k| !paragraf(k))) {
        y.join |= e.join;
    }
}

fn ekle(s: &mut String, k: &Word) {
    // Motor Çince cümlenin ilk harfine join koymaz; iki Çince harfin arasına yine de boşluk girmez.
    let cince = s.chars().next_back().is_some_and(cjk) && k.text.chars().next().is_some_and(cjk);
    if !s.is_empty() && !k.join && !cince && !s.ends_with('\n') && !k.text.starts_with('\n') {
        s.push(' ');
    }
    s.push_str(&k.text);
}

/// Kelimeleri birleştirir; paragraf işaretleri ("\n") korunur.
pub fn metin(kelimeler: &[Word]) -> String {
    let mut s = String::new();
    for k in kelimeler {
        ekle(&mut s, k);
    }
    s
}

fn zaman(sn: f32) -> String {
    let ms = (sn.max(0.0) as f64 * 1000.0).round() as u64;
    format!("{:02}:{:02}:{:02},{:03}", ms / 3_600_000, ms / 60_000 % 60, ms / 1000 % 60, ms % 1000)
}

// --- Boşluksuz yazıları bölme ---

/// Metin dar satıra mı yazılır? İçinde yabancı bir ad geçen boşluklu cümle eski satırda kalır.
fn dar(s: &str) -> bool {
    let b = s.chars().filter(|c| bosluksuz(*c)).count();
    b > 0 && (!s.contains(' ') || 2 * b >= s.chars().filter(|c| c.is_alphanumeric()).count())
}

/// `h[i]` öncekinden koparılırsa harf bozulmaz mı? Ünlü ve ton işaretleri öncekine, Tay/Lao ön ünlüleri sonrakine bağlıdır.
fn guvenli(h: &[char], i: usize) -> bool {
    let isaret = matches!(h[i], '\u{0300}'..='\u{036F}' | '\u{200C}' | '\u{200D}' | '\u{FE00}'..='\u{FE0F}' | '\u{3099}' | '\u{309A}' | '\u{FF9E}' | '\u{FF9F}'
        | '\u{0E2F}'..='\u{0E3A}' | '\u{0E45}'..='\u{0E4E}' | '\u{0EAF}'..='\u{0EBD}' | '\u{0EC6}'..='\u{0ECE}'
        | '\u{102B}'..='\u{103E}' | '\u{1056}'..='\u{1059}' | '\u{105E}'..='\u{1060}' | '\u{1062}'..='\u{1064}' | '\u{1067}'..='\u{106D}'
        | '\u{1071}'..='\u{1074}' | '\u{1082}'..='\u{108D}' | '\u{108F}' | '\u{109A}'..='\u{109D}' | '\u{17B4}'..='\u{17D3}' | '\u{17D7}' | '\u{17DD}');
    // Birmanca hece sonu ünsüzü (င်, န့်) ve üst üste yazım.
    let hece_sonu = matches!(h.get(i + 1), Some('\u{1039}' | '\u{103A}')) || matches!((h.get(i + 1), h.get(i + 2)), (Some('\u{1037}'), Some('\u{103A}')));
    let on_ek = matches!(h[i - 1], '\u{0E40}'..='\u{0E44}' | '\u{0EC0}'..='\u{0EC4}' | '\u{1039}' | '\u{17D2}' | '\u{200D}');
    !isaret && !hece_sonu && !on_ek
}

/// `h[i]`den önce satır bölünebilir mi? Noktalama öncekiyle, açan ayraç sonrakiyle, Latin sözcük ve sayı kendi içinde kalır.
fn kirilir(h: &[char], i: usize) -> bool {
    let (o, c) = (h[i - 1], h[i]);
    let acan = |c: char| matches!(c, '«' | '“' | '‘' | '「' | '『' | '《' | '〈' | '【' | '(' | '（' | '[');
    let latin = |c: char| c.is_alphanumeric() && !bosluksuz(c);
    let kucuk_kana = "ーぁぃぅぇぉっゃゅょゎァィゥェォッャュョヮヵヶ々".contains(c);
    guvenli(h, i) && !acan(o) && !kucuk_kana && (c.is_alphanumeric() || acan(c)) && !(latin(c) && (latin(o) || matches!(o, '.' | ',' | ':' | '\'' | '-')))
}

/// Dar metni en çok iki satıra yerleştirir: önce boşluktan, yoksa ortaya en yakın uygun yerden. Sığmazsa None.
fn dar_satirla(s: &str) -> Option<String> {
    let h: Vec<char> = s.chars().collect();
    if h.len() <= DAR_SATIR {
        return Some(s.into());
    }
    (1..h.len()).filter(|&i| h[i - 1] == ' ' || kirilir(&h, i)).filter_map(|i| {
        let (a, b): (String, String) = (h[..i].iter().collect(), h[i..].iter().collect());
        let (a, b) = (a.trim_end(), b.trim_start());
        let sigar = a.chars().count() <= DAR_SATIR && b.chars().count() <= DAR_SATIR;
        sigar.then(|| ((h[i - 1] != ' ', i.abs_diff(h.len() / 2)), format!("{a}\n{b}")))
    }).min_by_key(|x| x.0).map(|x| x.1)
}

/// Tek altyazıya sığmayan boşluksuz kelimeyi (motor Tayca ve Japoncada bütün öbeği tek kelime verir) bitişik
/// parçalara böler; zamanı harf sayısıyla paylaştırır.
fn bol(k: &Word) -> Vec<Word> {
    if !dar(&k.text) || dar_satirla(&k.text).is_some() {
        return vec![k.clone()];
    }
    let h: Vec<char> = k.text.chars().collect();
    let n = h.len();
    let an = |i: usize| if i == n { k.end } else { k.start + (k.end - k.start) * i as f32 / n as f32 };
    let (mut v, mut a) = (vec![], 0);
    while a < n {
        let mut b = (a + 1..n).find(|&i| kirilir(&h, i)).unwrap_or(n);
        if b - a > DAR_SATIR {
            b = (a + 1..=a + DAR_SATIR).rev().find(|&i| guvenli(&h, i)).unwrap_or(b);
        }
        v.push(Word { text: h[a..b].iter().collect(), start: an(a), end: an(b), join: a > 0 || k.join });
        a = b;
    }
    v
}

/// Uzun altyazıyı ortasına en yakın boşluktan iki satıra böler.
fn iki_satir(s: &str) -> String {
    if dar(s) {
        return dar_satirla(s).unwrap_or_else(|| s.into());
    }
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

/// `t` cümleyi bitiriyor mu? Boşluksuz yazıların kendi noktaları, sonraki söz bitişik olsa da bitirir; boşluksuz
/// dilde her nokta öyledir.
fn cumle_bitti(t: &str, sonraki_bitisik: bool) -> bool {
    t.trim_end_matches(['”', '’', '」', '』', '》', '）', '»']).ends_with(['。', '？', '！', '។', '။'])
        || !sonraki_bitisik && t.ends_with(['.', '?', '!', '…', '।', '۔', '؟'])
}

pub fn srt(bosluksuz_dil: bool, kelimeler: &[Word], sure: f32) -> String {
    let mut parcalar: Vec<Vec<Word>> = vec![];
    let mut simdiki: Vec<Word> = vec![];
    for k in kelimeler.iter().filter(|k| !k.text.trim().is_empty()).flat_map(bol) {
        if let Some(son) = simdiki.last() {
            let mut aday = metin(&simdiki);
            let harf = aday.chars().count() + 1 + k.text.chars().count();
            ekle(&mut aday, &k);
            let sigmaz = if dar(&aday) { dar_satirla(&aday).is_none() } else { harf > EN_COK_HARF };
            let uzun = sigmaz || k.end - simdiki[0].start > EN_COK_SANIYE;
            if cumle_bitti(&son.text, k.join && !bosluksuz_dil) || k.start - son.end > EN_COK_BOSLUK || uzun {
                parcalar.push(std::mem::take(&mut simdiki));
            }
        }
        simdiki.push(k);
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
        let s = srt(false, &[k("Merhaba.", 0.0, 0.5), k("Nasılsın?", 0.6, 1.2)], 5.0);
        assert_eq!(s, "1\n00:00:00,000 --> 00:00:00,600\nMerhaba.\n\n2\n00:00:00,600 --> 00:00:01,600\nNasılsın?\n\n");
    }

    #[test]
    fn hintce_urduca_cumle_sonu() {
        assert_eq!(satirlar(&srt(false, &[k("ठीक", 0.0, 0.4), k("है।", 0.4, 0.8), k("चलो", 0.9, 1.2)], 5.0)), [["ठीक है।"], ["चलो"]]);
        assert_eq!(satirlar(&srt(false, &[k("ٹھیک", 0.0, 0.4), k("ہے۔", 0.4, 0.8), k("چلو", 0.9, 1.2)], 5.0)), [["ٹھیک ہے۔"], ["چلو"]]);
    }

    #[test]
    fn arapca_soru_isareti() {
        assert_eq!(satirlar(&srt(false, &[k("كيف", 0.0, 0.4), k("حالك؟", 0.4, 0.8), k("بخير", 0.9, 1.2)], 5.0)), [["كيف حالك؟"], ["بخير"]]);
    }

    #[test]
    fn cince_satir_tasmaz() {
        let metin: String = "天地玄黄宇宙洪荒日月盈昃辰宿列张".chars().cycle().take(60).collect();
        let s = srt(false, &birimler(&metin)[..], 10.0);
        tasmaz(&s);
        assert_eq!(satirlar(&s).iter().map(|p| p.iter().map(|x| x.chars().count()).collect()).collect::<Vec<Vec<_>>>(), [vec![21, 21], vec![18]]);
        assert_eq!(satirlar(&s).concat().concat(), metin);
    }

    #[test]
    fn cince_noktalama_ve_latince() {
        // Cümle sonu bitişik yazılsa da böler.
        assert_eq!(satirlar(&srt(false, &birimler("你好。再见！"), 5.0)), [["你好。"], ["再见！"]]);
        // Satır noktalamayla başlamaz, Latin sözcük ortadan bölünmez.
        let mut w = birimler("天地玄黄宇宙洪荒日月盈昃辰宿列张寒来暑");
        w.push(Word { join: true, ..k("iPhone，", 2.0, 2.4) });
        w.push(Word { join: true, ..k("好", 2.4, 2.5) });
        let s = srt(false, &w, 5.0);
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
                let s = srt(false, &[k(&metin, 0.0, 12.0)], 12.0);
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
        let s = srt(false, &[k("สวัสดีครับผมชื่อ", 0.0, 1.0), k("สมชายยินดีที่ได้รู้", 1.1, 2.0)], 5.0);
        assert_eq!(satirlar(&s), [["สวัสดีครับผมชื่อ", "สมชายยินดีที่ได้รู้"]]);
    }

    #[test]
    fn boslukla_yazilanlar_degismez() {
        // İçinde Çince bir ad geçen Türkçe cümle ve Korece eski 42 harflik satırı kullanır.
        for s in ["Bugün Pekin'e yani 北京 şehrine gidiyoruz.", "오늘은 날씨가 아주 좋아서 공원에 갔습니다 정말로요"] {
            let w: Vec<Word> = s.split(' ').enumerate().map(|(i, x)| k(x, i as f32 * 0.3, i as f32 * 0.3 + 0.3)).collect();
            assert_eq!(satirlar(&srt(false, &w, 9.0)), [[s]]);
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
    fn bosluksuz_diller() {
        for d in ["zh-Hans", "zh-Hant", "yue", "ja", "ja-Hira", "ja-Kana", "th", "lo", "km", "my", "ZH_hans"] {
            assert!(bosluksuz_dil_mi(d), "{d}");
        }
        for d in ["tr", "en", "ko", "hi-Deva", "no-Bokmål", "sr_latn", "mn", "kk", ""] {
            assert!(!bosluksuz_dil_mi(d), "{d}");
        }
    }

    #[test]
    fn bitisik_yazi() {
        // Kaydın ilk sözü (kesin ya da geçici) boşluksuz dilde her zaman bitişir: rakam ve Latin harf de.
        for s in ["你好", "はい", "ครับ", "“你好”", "2026年", "3", "OK.", "iPhone"] {
            assert!(bitisik(true, None, &k(s, 0.0, 0.1)), "{s}");
        }
        for (a, b) in [("价格是100。", "3个"), ("共3。", "2026年"), ("你好。", "OK"), ("OK.", "你好"), ("OK.", "3个"), ("第3。", "OK"), ("ครับ.", "OK"), ("OK.", "ဒီ"), ("OK", "。")] {
            assert!(bitisik(true, Some(&k(a, 0.0, 0.1)), &k(b, 0.1, 0.2)), "{a} {b}");
        }
        // Boşluklu yazıdan iki harf değiyorsa boşluk kalır; noktalama sayılmaz.
        for (a, b) in [("OK.", "Yes"), ("你好OK。", "“Yes”")] {
            assert!(!bitisik(true, Some(&k(a, 0.0, 0.1)), &k(b, 0.1, 0.2)), "{a} {b}");
        }
        // Boşluklu dilde yalnızca motorun sözü geçer.
        for s in ["Merhaba", "안녕", "हाँ", "نعم", "2026", "«Да»"] {
            assert!(!bitisik(false, None, &k(s, 0.0, 0.1)), "{s}");
            assert!(!bitisik(false, Some(&k("Selam 3.", 0.0, 0.1)), &k(s, 0.1, 0.2)), "{s}");
        }
        assert!(bitisik(false, Some(&k("a", 0.0, 0.1)), &Word { join: true, ..k("b", 0.1, 0.2) }));
    }

    /// Motorun verdiği gibi: her cümle ayrı parçadır ve ilk kelimesi bitişik değildir.
    fn parcala(dil: &str, parcalar: &[&str]) -> Vec<Word> {
        let mut d = vec![];
        for p in parcalar {
            let bas = d.len() as f32;
            parca_ekle(bosluksuz_dil_mi(dil), &mut d, p.split(' ').enumerate().map(|(i, x)| k(x, bas + i as f32 * 0.4, bas + i as f32 * 0.4 + 0.4)));
        }
        d
    }

    #[test]
    fn parcalar_arasi_bosluk() {
        let duz = |dil, p: &[&str]| metin(&parcala(dil, p));
        assert_eq!(duz("tr", &["Merhaba dünya.", "Nasılsın?", "3 kişi."]), "Merhaba dünya. Nasılsın? 3 kişi.");
        assert_eq!(duz("ko", &["안녕하세요.", "3 명"]), "안녕하세요. 3 명");
        assert_eq!(duz("zh-Hans", &["你好。", "今天"]), "你好。今天");
        assert_eq!(duz("zh-Hans", &["价格是100。", "3个"]), "价格是100。3个");
        assert_eq!(duz("zh-Hans", &["OK.", "Yes.", "2026年"]), "OK. Yes.2026年");
        assert_eq!(duz("ja", &["はい.", "そうです"]), "はい.そうです");
        // Parçanın içindeki boşluğu model yazmıştır, kalır.
        assert_eq!(duz("th", &["สวัสดี ครับ.", "ผม"]), "สวัสดี ครับ.ผม");
        assert_eq!(duz("km", &["សួស្តី។", "3"]), "សួស្តី។3");
    }

    #[test]
    fn paragraflama_baglari_bozmaz() {
        let eski = parcala("zh-Hans", &["价格是100。", "3个。", "OK.", "Yes."]);
        // Motorun yeniden verdiği: bağsız kelimeler ve araya giren paragraf.
        let mut yeni = vec![k("价格是100。", 0.0, 0.4), k("3个。", 1.0, 1.4), k("\n\n", 2.0, 2.0), k("OK.", 2.0, 2.4), k("Yes.", 3.0, 3.4)];
        baglari_tasi(&eski, &mut yeni);
        assert_eq!(metin(&yeni), "价格是100。3个。\n\nOK. Yes.");
        let mut tr = vec![k("Bir.", 0.0, 0.4), k("3", 1.0, 1.4)];
        baglari_tasi(&parcala("tr", &["Bir.", "3"]), &mut tr);
        assert_eq!(metin(&tr), "Bir. 3");
    }

    /// Parçalar bitişse de altyazı cümle sonunda bölünür (Tayca cümleye motor "." koyar).
    #[test]
    fn bitisen_parcalar_altyazida_ayrilir() {
        assert_eq!(satirlar(&srt(true, &parcala("th", &["ครับ.", "3 คน"]), 5.0)), [["ครับ."], ["3 คน"]]);
    }

    #[test]
    fn paragraf_metinde_kalir_srtde_kalmaz() {
        let mut p = k("\n\n", 0.5, 0.5);
        p.join = true;
        let ws = [k("Bir.", 0.0, 0.5), p, k("İki.", 2.0, 2.5)];
        assert_eq!(metin(&ws), "Bir.\n\nİki.");
        assert!(srt(false, &ws, 3.0).contains("2\n00:00:02,000 --> 00:00:03,000\nİki."));
    }

    #[test]
    fn uzun_satir_turkce_harfte_bolunur() {
        let s = iki_satir("Şöyle ığdır çığlığı üstüne öğütülmüş bir cümle yazıyoruz işte");
        assert_eq!(s.lines().count(), 2);
    }

    #[test]
    fn bos_kayit() {
        assert_eq!(srt(false, &[], 10.0), "");
    }
}
