// araclar/paketler.py üretir; elle değiştirme.
package tr.sestenmetne

/** Bir dil paketi. [boyut] inen .gz dosyasının, [sha] açılmış .tzf dosyasınındır. */
class Paket(val ad: String, val diller: List<String>, val boyut: Long, val sha: String)

/** tinyasr'ın dil paketleri (commit c2e03f2). */
object Paketler {
    val hepsi: List<Paket> = listOf(
        Paket("am", listOf("am"), 36730123, "a055c0c0e7b50a5ee20f1a7185f8da096138e3f6f863abac93cb2eae8f4b59e6"),
        Paket("ar", listOf("ar", "ar-EG", "ar-Levantine", "ar-Gulf", "ar-IQ", "ar-MA", "ar-DZ", "ar-TN", "ar-LY", "ar-SD", "ar-YE", "ar-MR"), 31288207, "9d7104277ee5cb5e6e2b66ad135ea1eea841ea43b1eb4108227e1ad47bcfaf41"),
        Paket("be", listOf("be"), 36771925, "9a7deed4e0a6d5e9a6c700b4f50a450fccd0866c13aebea8cd6600aca3491e40"),
        Paket("bg-sr-hr-bs-sl-mk", listOf("bg", "sr", "sr_latn", "hr", "bs", "sl", "mk"), 36792926, "e368b3d48c6cf6d33f7b601eda3eed32c29240ac84ee03950daedcc41e4f9eb3"),
        Paket("bn", listOf("bn"), 35834382, "4ffebaba81f6b29ea4a17e36c7027469b582ef53bd813c640176db3418bb8d04"),
        Paket("el", listOf("el"), 35845004, "1812d4438bf59356ffc03658f2a6889b59a7dec00269f3735a0c7465e55c5c6a"),
        Paket("en-es-it-pt", listOf("en", "es", "it", "pt"), 32201841, "93d31b5893148bc52012611ad0075fd84d1b51eee5b32bac8fca39fa1c8afdf3"),
        Paket("en-km", listOf("en", "km"), 30127841, "5ab914b9d8e694ebfbb97483e732b0988ba2921baf4d36ce65f75182ca8d92d1"),
        Paket("en-ru-uk", listOf("en", "ru", "uk"), 33400935, "78ab8bfdf294829dcc804ec9403283bb9ce4e69483ea59812c49ea5934b7ee69"),
        Paket("fa", listOf("fa"), 35815700, "a80a02ad9ebf8d07b44ab748f7117a76406dab060b4db24d919095e4aab18d8e"),
        Paket("fr-de", listOf("fr", "de"), 32274593, "18d414e8063fc51930fde88790432d1072043f8a23962c494371471d3cdbb4dc"),
        Paket("gu-bn-pa-si-or-as", listOf("gu", "bn", "pa", "si", "or", "as"), 38290793, "51e11a0bd0b8f4d5ca1f5fd30211fb9f5f06e9de6a19a7a14af079e7c96bbab1"),
        Paket("he", listOf("he"), 37799563, "5e31c234cc34fa53237b0064ddf077f2d82379948b7897390817b63c9e6e02bf"),
        Paket("hi-mr-ur", listOf("hi", "hi-Deva", "mr", "mr-Deva", "ur"), 31845599, "8b936c34c4aa1857425c016e5e304db87419129d3509835fd539ade5ddd4a133"),
        Paket("hu-fi-et", listOf("hu", "fi", "et"), 37774766, "0195c174615b8ebf537631b4d7e701afccb4267fbca371d0db6b58ab89790566"),
        Paket("id-ms", listOf("id", "ms"), 31307751, "6cf71c6dff66da4e56b82cba4aa1b2042674cd3da3ba599e84e9fdf9b3533b3b"),
        Paket("ja", listOf("ja", "ja-Hira", "ja-Kana"), 38764152, "a26b9d0a81371d26fd8bb53feff6488051496d9843da86a74f5838dc560b6da8"),
        Paket("ka-hy", listOf("ka", "hy"), 36813389, "597b4283e5d0656afa6442e6e01d080370b4706e089fc518c429cc75a971d2df"),
        Paket("kk-ky", listOf("kk", "ky"), 37766871, "10a4794ec58ad81a25be9e41e15c06f7a0e8fb567091730cdf69309a50a094fd"),
        Paket("ko", listOf("ko"), 37771646, "e35c44fd5da9f41daed7a7a2f18ef5cf3c00946a828de698258a28dce367dc4b"),
        Paket("ku", listOf("ku-Kurmanji", "ku-Sorani"), 36787172, "0c0a05fb7876b20ebe3abbe58ccddf56f2294561bd75ee175e4a8939f26d20ca"),
        Paket("lt-lv", listOf("lt", "lv"), 36807639, "6b9cd898258b9e7eef85879e0b41a2af56e91ca6975aa5a570ef3e5f3b388148"),
        Paket("mn", listOf("mn"), 36715471, "499b413f1e53cedb90c535c62ed024622130e67bfe0762fcf4b8a075b583d32d"),
        Paket("my", listOf("my"), 35838550, "98a6517d220300f8fe9ff2a40b54097a0157149f2efbdf3bc453377b4c65ea09"),
        Paket("nl-sv-no-da-is-af", listOf("nl", "sv", "no-Bokmål", "no-Nynorsk", "da", "is", "af"), 38278216, "e1e95c3cee91f2c3f812ef772588260b91312858924b791976af831baa1604be"),
        Paket("pl-cs-sk", listOf("pl", "cs", "sk"), 31813790, "85fe86f3c4dd21c290d8e564def1b3c0b45c92590a39f17baf3205d16189ca84"),
        Paket("ro-sq", listOf("ro", "sq"), 36809390, "4e87e1938a0ec5c6e709c9e8188cb206e70c85abaa02097ce4ea2d7e6da335bf"),
        Paket("ta-te-kn-ml", listOf("ta", "te", "kn", "ml"), 38749394, "f00f25e36f8c93b2fa5dc013551082da6084efc23154eab9f60aaf35500659e4"),
        Paket("tg", listOf("tg"), 36742404, "1b08f1e609a6d5f92e7f1e38ef9177318736edba49846278df07078a0ae0fd21"),
        Paket("th-lo", listOf("th", "lo"), 36804890, "2d80ed75a6ac3e7e7bf7a584f8ec3c879e82f100e5d0a5559147623e1764a42e"),
        Paket("tk", listOf("tk"), 36778359, "949368e54cf9627e7efb169359b4efbc371a05f72db30a0065d5cb939d579fac"),
        Paket("tr-az", listOf("tr", "az"), 31313514, "7026d94521e77c9a85daa14a24a5b255cb27fce9455de2bb4d1c92a3ff2cd3e6"),
        Paket("tt-ba", listOf("tt", "ba"), 37754690, "ec7282b816c9a8f2086b3ca97ee88a585f14b576c27fed3679b79039700b326c"),
        Paket("uz", listOf("en", "uz-Latn", "uz-Latin-Russian", "uz-Cyrl"), 34192850, "1d792a998e99f902e9fb5222efcbf9c0672bcd933f7b547f796dc5e29586058a"),
        Paket("vi", listOf("vi"), 36794081, "6c4f2ad58ad6444bae8c636c98d0ed6ef8305f266bac5769d948dcb366ade31f"),
        Paket("yue", listOf("yue"), 39728127, "a1976fee77ded43003a17bfd6c77645b264c79b3d09543e2bb07d26fa648132c"),
        Paket("zh", listOf("zh-Hans", "zh-Hant"), 37248441, "77e634e6b16298862169df056b9f279dc9d4fd13f982eccc4f690c86a35e1bdd"),
    )

    /** Açılmış dosyanın SHA-256 özetinden (küçük harf) paketi bulur. */
    fun bul(sha: String): Paket? = hepsi.find { it.sha == sha }

    /** Dilin önerilen paketi. Dil birkaç pakette varsa en az dilli olan seçilir; ayrıcalıklar elle belirlenir. */
    fun dilIcin(kod: String): Paket? {
        val secilen = when (kod) { "en" -> "en-ru-uk"; else -> null }
        return hepsi.filter { if (secilen != null) it.ad == secilen else kod in it.diller }.minByOrNull { it.diller.size }
    }

    fun adres(p: Paket): String = "https://raw.githubusercontent.com/dkaraush/tinyasr/c2e03f26442ab2e4b9e14c3919a85eede2f86d84/models/${p.ad}.tzf.gz"
}
