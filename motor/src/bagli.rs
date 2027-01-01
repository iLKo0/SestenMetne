//! Modelden ödünç alan oturumu, ödünç aldığı modelle birlikte taşır. Köprüdeki tek ömür uzatma buradadır.
use std::ops::{Deref, DerefMut};
use std::sync::Arc;

/// `ic`, `_sahip`in içini ödünç alır. Alanlar yazıldıkları sırayla bırakılır: önce `ic`, sonra `_sahip`. Sıra değişmemeli.
pub struct Bagli<T, M: 'static> {
    ic: T,
    _sahip: Arc<M>,
}

impl<T, M> Bagli<T, M> {
    /// `ac` aldığı başvuruyu yalnızca döndürdüğü değerin içinde tutabilir, başka yere saklayamaz.
    pub fn yeni(sahip: Arc<M>, ac: impl FnOnce(&'static M) -> Result<T, String>) -> Result<Self, String> {
        // SAFETY: Yalnızca ömür uzatılıyor. Model Arc'ın içinde, öbekte durur: `Bagli` taşınsa da yeri değişmez.
        // `_sahip` yaşadıkça silinmez ve `Arc` paylaşıldığı için kimse ona `&mut` alamaz. `ic` ondan önce bırakılır
        // (alan sırası), `ac` hata verirse ya da panikle çıkarsa `sahip` yine ondan sonra bırakılır. `ic` dışarı
        // verilmez; `Deref` ile yalnızca `Bagli` ömrünce ödünç alınır.
        let m: &'static M = unsafe { &*Arc::as_ptr(&sahip) };
        Ok(Bagli { ic: ac(m)?, _sahip: sahip })
    }
}

impl<T, M> Deref for Bagli<T, M> {
    type Target = T;
    fn deref(&self) -> &T {
        &self.ic
    }
}

impl<T, M> DerefMut for Bagli<T, M> {
    fn deref_mut(&mut self) -> &mut T {
        &mut self.ic
    }
}

#[cfg(test)]
mod testler {
    use super::*;
    use std::sync::Mutex;

    type Gunluk = Arc<Mutex<Vec<&'static str>>>;
    struct Model(Gunluk);
    impl Drop for Model {
        fn drop(&mut self) {
            self.0.lock().unwrap().push("model");
        }
    }
    struct Oturum<'m>(&'m Model);
    impl Drop for Oturum<'_> {
        fn drop(&mut self) {
            self.0.0.lock().unwrap().push("oturum");
        }
    }

    #[test]
    fn model_son_oturumdan_sonra_silinir() {
        let g = Gunluk::default();
        let model = Arc::new(Model(g.clone()));
        let a = Bagli::yeni(model.clone(), |m| Ok(Oturum(m))).unwrap();
        let b = Box::new(Bagli::yeni(model.clone(), |m| Ok(Oturum(m))).unwrap());
        // Dil değişti: önbellek kendi kopyasını bıraktı, oturumlar sürüyor.
        drop(model);
        assert!(g.lock().unwrap().is_empty());
        drop(a);
        assert_eq!(*g.lock().unwrap(), ["oturum"]);
        assert!(Arc::ptr_eq(&b.0.0, &g));
        drop(b);
        assert_eq!(*g.lock().unwrap(), ["oturum", "oturum", "model"]);
    }

    #[test]
    fn acilamayan_oturum_modeli_tutmaz() {
        let g = Gunluk::default();
        let r = Bagli::<Oturum, _>::yeni(Arc::new(Model(g.clone())), |_| Err("bu dil yok".into()));
        assert_eq!(r.err().unwrap(), "bu dil yok");
        assert_eq!(*g.lock().unwrap(), ["model"]);
    }
}
