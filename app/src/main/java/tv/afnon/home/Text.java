package tv.afnon.home;

import com.batoulapps.adhan.CalculationMethod;
import com.batoulapps.adhan.CalculationParameters;
import com.batoulapps.adhan.Madhab;

/** Interface strings for both locales, taken from the `t` tables in design/Home.dc.html. */
final class Text {
    final boolean ar;
    /** Eastern Arabic digits (٠١٢٣). Its own setting; defaults to on in Arabic. */
    final boolean eastern;

    Text(boolean ar, boolean eastern) {
        this.ar = ar;
        this.eastern = eastern;
    }

    String d(String s) {
        if (!eastern) return s;
        // "·" beside Eastern digits reads as a zero (٠); Arabic punctuation takes its own comma instead.
        s = s.replace(" · ", "، ");
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            b.append(c >= '0' && c <= '9' ? (char) ('٠' + (c - '0')) : c);
        }
        return b.toString();
    }

    /** The " · " between parts of a line; a comma where "·" would sit beside Eastern digits. */
    String sep() { return d(" · "); }

    /** The arch verse's reference (An-Nisa 4:103), in the screen's digits like every other number. */
    String ref() { return ar ? d("النساء 103") : d("An-Nisa 4:103"); }
    String nextPrayer() { return ar ? "الصلاة القادمة" : "NEXT PRAYER"; }
    String today() { return ar ? "مواقيت اليوم والقبلة" : "Today & Qibla"; }
    String settings() { return ar ? "الإعدادات" : "Settings"; }
    /** The saved city in this language; set by {@link Screen#loadText}. */
    String cityName = "";
    String city() { return cityName; }
    String fav() { return ar ? "المفضلة" : "FAVOURITES"; }
    String more() { return ar ? "المزيد" : "MORE"; }
    /** Home's tile: the label over the count. */
    String all(int n) { return d((ar ? "كل التطبيقات" : "All apps") + "\n" + n); }
    String ampm(boolean am) { return ar ? (am ? "ص" : "م") : (am ? "AM" : "PM"); }
    String adhanAt() { return ar ? "الأذان" : "Adhan at"; }
    String nowTag() { return ar ? "الآن" : "NOW"; }
    String nextTag() { return ar ? "التالية" : "NEXT"; }
    String jumuahLabel() { return ar ? "صلاة الجمعة" : "JUMU'AH"; }
    String jumuah() { return ar ? "الجمعة" : "Jumu'ah"; }
    String kahf() { return ar ? "سورة الكهف اليوم" : "Surat Al-Kahf today"; }
    String iftarIn() { return ar ? "الإفطار بعد" : "IFTAR IN"; }
    String iftar() { return ar ? "الإفطار" : "Iftar"; }
    String iftarTag() { return ar ? "الإفطار" : "IFTAR"; }
    String suhoorTag() { return ar ? "الإمساك" : "SUHOOR"; }
    String suhoorEnds(String time) { return d(ar ? "السحور حتى " + time : "Suhoor ends " + time); }
    String comingSoon() { return ar ? "هذه الشاشة قادمة في التحديث التالي" : "This screen comes in the next update"; }

    String hintOk(String what) { return "OK  " + what; }
    String hintApps() { return ar ? "◀  التطبيقات" : "▶  Apps"; }
    String hintMore() { return ar ? "▼  المزيد" : "▼  More"; }
    String hintFavs() { return ar ? "▲  المفضلة" : "▲  Favourites"; }
    String open(String app) { return ar ? "فتح " + app : "Open " + app; }
    String network() { return ar ? "إعدادات الشبكة" : "Network settings"; }

    // Inputs panel (design/Inputs.dc.html)
    String inputs() { return ar ? "مصادر الإدخال" : "Inputs"; }
    String inputSwitch() { return ar ? "تبديل" : "Switch"; }
    /** The panel's first row: the TV's own channels, from its built-in receiver. */
    String inputChannels() { return ar ? "قنوات التلفاز" : "TV channels"; }
    String inputOn() { return ar ? "متصل" : "Connected"; }
    String inputOff() { return ar ? "غير متصل" : "Not connected"; }

    // Screensaver (design/Screensaver.dc.html)
    /**
     * "in 27 min". Arabic counts take their proper forms: دقيقة واحدة، دقيقتين، ٣–١٠ دقائق، ١١+ دقيقة. An hour
     * or more reads as h:mm, as on Prayer day.
     */
    String inMinutes(long minutes, String hoursAndMinutes) {
        if (minutes >= 60) return in(hoursAndMinutes);
        if (!ar) return d("in " + minutes + " min");
        if (minutes <= 1) return "بعد دقيقة واحدة";
        if (minutes == 2) return "بعد دقيقتين";
        return d("بعد " + minutes + (minutes <= 10 ? " دقائق" : " دقيقة"));
    }

    // Reminder and call to prayer (design/Home.dc.html approach/now, design/ApproachVideo.dc.html)
    String apLabel() { return ar ? "اقتربت الصلاة" : "PRAYER APPROACHING"; }
    /** "Asr in 13 minutes". */
    String apTitle(String prayer, long minutes, String hoursAndMinutes) {
        if (!ar && minutes < 60) return d(prayer + " in " + minutes + (minutes == 1 ? " minute" : " minutes"));
        return prayer + " " + inMinutes(minutes, hoursAndMinutes);
    }
    String apSub(CharSequence time) { return d((ar ? "الأذان " : "Adhan at ") + time + (ar ? " · رجوع للإغلاق" : " · Back to dismiss")); }
    String apOk() { return ar ? "حسنًا" : "Got it"; }
    String bannerSub(CharSequence time, int seconds) {
        return d((ar ? "الأذان " : "Adhan ") + time + (ar ? " · يختفي خلال " + seconds + " ث" : " · hides in " + seconds + " s"));
    }
    String nowLabel() { return ar ? "حان الآن وقت صلاة" : "IT'S TIME FOR"; }
    String play() { return ar ? "تشغيل الأذان" : "Play adhan"; }
    String stop() { return ar ? "إيقاف الأذان" : "Stop adhan"; }
    String dismiss() { return ar ? "إغلاق" : "Dismiss"; }
    // Radio: Home's pill and card, the screen-off view, the screensaver line and the Settings section.
    String radio() { return ar ? "الإذاعة" : "Radio"; }
    String station(Radio.Station s) { return d(ar ? s.ar : s.en); }
    String stationWhere(Radio.Station s) { return d(ar ? s.whereAr : s.whereEn); }
    /** A station in a list: its name and place, since several are called إذاعة القرآن الكريم. */
    String stationChoice(Radio.Station s) { return s.reciter ? station(s) : station(s) + sep() + stationWhere(s); }
    String stationRow() { return ar ? "المحطة" : "Station"; }
    String[] stationGroups() {
        return ar ? new String[] {"إذاعات القرآن الكريم", "القرّاء"} : new String[] {"Quran radio stations", "Reciters"};
    }
    String radioStatus(int s) {
        switch (s) {
            case Radio.PLAYING: return ar ? "على الهواء" : "On air";
            case Radio.CONNECTING: return ar ? "جارٍ الاتصال…" : "Connecting…";
            case Radio.RETRYING: return ar ? "انقطع البث · نعيد المحاولة" : "Signal lost · retrying";
            case Radio.PAUSED: return ar ? "متوقفة للأذان" : "Paused for the adhan";
            default: return ar ? "متوقفة" : "Off";
        }
    }
    String radioPlay() { return ar ? "تشغيل" : "Play"; }
    String radioStop() { return ar ? "إيقاف" : "Stop"; }
    String screenOff() { return ar ? "إطفاء الشاشة" : "Screen off"; }
    String radioNote() {
        return d(ar ? "تستمر في الرئيسية وشاشة التوقف · تتوقف إذا شغّل تطبيق آخر صوتًا"
                    : "Keeps playing on Home and the screensaver · stops when another app plays sound");
    }
    String screenOffNote() {
        return d(ar ? "الشاشة مطفأة والإذاعة تعمل · اضغط أي زر للعودة" : "Screen off, radio playing · press any key to come back");
    }
    String hintClose() { return ar ? "رجوع  إغلاق" : "Back  Close"; }
    String sectionRadio() { return ar ? "الإذاعة" : "Radio"; }
    String radioRowHelp(Radio.Station s) { return stationWhere(s) + (ar ? " · تحتاج إلى الإنترنت" : " · needs the internet"); }
    String afterAdhanRow() { return ar ? "بعد الأذان" : "After the adhan"; }
    String afterAdhanHelp() { return ar ? "تتوقف الإذاعة أثناء الأذان ثم…" : "The radio pauses for the adhan, then…"; }
    String[] afterAdhanChoices() { return ar ? new String[] {"تُستأنف", "تبقى متوقفة"} : new String[] {"Resumes", "Stays off"}; }
    String radioDarkRow() { return ar ? "إطفاء الشاشة أثناء الاستماع" : "Screen off while listening"; }
    String radioDarkHelp() {
        return d(ar ? "توفير الكهرباء: تنطفئ الشاشة وتستمر الإذاعة · أي زر يعيدها"
                    : "Saves power: the screen goes dark, the radio keeps playing · any key brings it back");
    }
    String[] radioDarkChoices() {
        return ar ? new String[] {"مع شاشة التوقف", "بعدها بـ 15 د", "أبدًا"} : new String[] {"With screensaver", "15 min later", "Never"};
    }

    /** The call screen's hint: how it closes by itself (Settings → Reminders); 0 is when the adhan ends. */
    String nowHint(int minutes) {
        if (minutes == 0) return d(ar ? "رجوع للإغلاق · يُغلق تلقائيًا بعد الأذان" : "Back to dismiss · closes by itself after the adhan");
        return d(ar ? "رجوع للإغلاق · يُغلق تلقائيًا بعد " + (minutes == 1 ? "دقيقة" : minutes + " دقائق")
                    : "Back to dismiss · closes by itself after " + minutes + " min");
    }
    String callCloseRow() { return ar ? "إغلاق شاشة الأذان" : "Close the call screen"; }
    String callCloseHelp() { return ar ? "ثم تعود إلى ما كنت تشاهده" : "Then back to what you were watching"; }
    /** In the order of the row's minutes: 0 (after the adhan), 1, 5, 10. */
    String[] callCloseChoices() {
        return ar ? new String[] {"بعد الأذان", "1 د", "5 د", "10 د"} : new String[] {"After adhan", "1 min", "5 min", "10 min"};
    }
    String voiceRow() { return ar ? "صوت الأذان" : "Adhan voice"; }
    String voiceHelp() { return ar ? "لكل الصلوات عدا الفجر · يُسمع عند التنقل في القائمة" : "Every prayer but Fajr · plays as you move through the list"; }
    String fajrVoiceRow() { return ar ? "أذان الفجر" : "Fajr adhan"; }
    String fajrVoiceHelp() { return ar ? "يُفضَّل أذان فيه «الصلاة خير من النوم»" : "Best with “prayer is better than sleep”"; }

    // All apps (design/AllApps.dc.html)
    String allTitle() { return ar ? "كل التطبيقات" : "All apps"; }
    String back() { return ar ? "رجوع" : "Back"; }
    /** "Asr in", followed by the countdown. */
    String chip(String prayer) { return ar ? prayer + " بعد" : prayer + " in"; }
    String favNote(int position) {
        String[] ord = {"الأول", "الثاني", "الثالث", "الرابع"};
        return ar ? "في المفضلة · " + ord[position - 1] : d("In favourites · position " + position);
    }
    String notFav() { return ar ? "اضغط مطولًا على OK لوضعه في المفضلة" : "Hold OK to put it in favourites"; }
    String hintOpen() { return ar ? "OK  فتح" : "OK  Open"; }
    String hintHold() { return ar ? "اضغط مطولًا  ترتيب المفضلة أو الحذف" : "Hold OK  Arrange or uninstall"; }
    String moveEarlier() { return ar ? "تقديمه في المفضلة" : "Move earlier in favourites"; }
    String moveLater() { return ar ? "تأخيره في المفضلة" : "Move later in favourites"; }
    String putInPlaceOf(String app) { return ar ? "ضعه في المفضلة مكان " + app : "Put in favourites instead of " + app; }
    String uninstall() { return ar ? "إلغاء تثبيت التطبيق" : "Uninstall"; }
    String cancel() { return ar ? "إلغاء" : "Cancel"; }
    String favourite() { return ar ? "مفضل" : "Favourite"; }

    // Prayer day (design/PrayerDay.dc.html)
    String dayTitle() { return ar ? "مواقيت اليوم" : "Today's prayers"; }
    String home() { return ar ? "الرئيسية" : "Home"; }
    String school(Madhab m) {
        if (m == Madhab.HANAFI) return ar ? "العصر: الحنفي" : "Asr: Hanafi";
        return ar ? "العصر: الجمهور (شافعي)" : "Asr: standard (Shafi‘i)";
    }

    String methodName(Method m) {
        switch (m.id) {
            case "UMM_AL_QURA": return ar ? "أم القرى، مكة المكرمة" : "Umm al-Qura, Makkah";
            case "MUSLIM_WORLD_LEAGUE": return ar ? "رابطة العالم الإسلامي" : "Muslim World League";
            case "KARACHI": return ar ? "جامعة العلوم الإسلامية، كراتشي" : "University of Islamic Sciences, Karachi";
            case "DUBAI": return ar ? "دبي" : "Dubai";
            case "KUWAIT": return ar ? "الكويت" : "Kuwait";
            case "QATAR": return ar ? "قطر" : "Qatar";
            case "NORTH_AMERICA": return ar ? "الجمعية الإسلامية لأمريكا الشمالية" : "ISNA, North America";
            case "MOON_SIGHTING_COMMITTEE": return ar ? "لجنة رؤية الهلال" : "Moonsighting Committee";
            case "SINGAPORE": return ar ? "سنغافورة" : "Singapore";
            case "OMAN_AWQAF": return ar ? "وزارة الأوقاف والشؤون الدينية، سلطنة عُمان" : "Ministry of Awqaf, Oman";
            case "MOROCCO_HABOUS": return ar ? "وزارة الأوقاف والشؤون الإسلامية، المملكة المغربية" : "Ministry of Habous, Morocco";
            default: return ar ? "الهيئة المصرية العامة للمساحة" : "Egyptian General Authority of Survey";
        }
    }

    /**
     * "Fajr angle 19.5° · Isha 17.5°", or Isha as minutes after Maghrib where the method fixes it that way, and
     * the minutes a method adds to Dhuhr, Asr and Maghrib where it does.
     */
    String methodAngles(Method m) {
        CalculationParameters p = m.parameters();
        String fajr = (ar ? "زاوية الفجر " : "Fajr angle ") + trim(p.fajrAngle) + "°";
        String isha = p.ishaInterval > 0
            ? (ar ? "العشاء بعد المغرب بـ " + p.ishaInterval + " دقيقة" : "Isha " + p.ishaInterval + " min after Maghrib")
                // PrayerDay makes Umm al-Qura's 120 in Ramadan.
                + (m == Method.UMM_AL_QURA ? (ar ? " (120 في رمضان)" : " (120 in Ramadan)") : "")
            : (ar ? "العشاء " : "Isha ") + trim(p.ishaAngle) + "°";
        int plus = m.dayAdjustment();
        String extra = m == Method.MOROCCO_HABOUS
            ? ar ? " · الظهر +5 دقائق · أفق كل مدينة" : " · Dhuhr +5 min · each city's horizon"
            : plus == 0 ? ""
            : ar ? " · +" + plus + " دقائق للظهر والعصر والمغرب" : " · Dhuhr, Asr and Maghrib +" + plus + " min";
        return d(fajr + " · " + isha + extra);
    }

    private static String trim(double v) {
        return v == Math.rint(v) ? String.valueOf((int) v) : String.valueOf(v);
    }

    // Settings (design/Settings.dc.html)
    String sectionPrayer() { return ar ? "مواقيت الصلاة" : "Prayer times"; }
    String sectionAdjust() { return ar ? "تعديل المواقيت" : "Adjust the times"; }
    /** A time's adjustment between its − and + buttons: "+2", "0", "-3" (minutes). */
    String minutesSigned(int n) {
        // Left-to-right embedding: in an Arabic line the sign would otherwise land after the number ("2+").
        return "‪" + d(n > 0 ? "+" + n : String.valueOf(n)) + "‬";
    }
    /** Under each time's name: what it is with the adjustment (Fajr is tomorrow's after Isha), and what the buttons do. */
    String adjustTimeHelp(String time, boolean tomorrow) {
        return d(ar ? (tomorrow ? "غدًا " : "اليوم ") + time + " · بالدقائق، حتى 30 قبله أو بعده"
                    : (tomorrow ? "Tomorrow " : "Today ") + time + " · in minutes, up to 30 earlier or later");
    }
    String sectionReminders() { return ar ? "التنبيهات والأذان" : "Reminders & adhan"; }
    String sectionDisplay() { return ar ? "العرض واللغة" : "Display & language"; }
    String sectionNetwork(String ssid) { return ssid == null ? (ar ? "الشبكة" : "Network") : (ar ? "الشبكة · " : "Network · ") + ssid; }
    String sectionDevice() { return ar ? "إعدادات الجهاز" : "Device settings"; }
    String sectionNews() { return ar ? "ما الجديد" : "What's new"; }
    /** A release's heading on the What's new page: «أفنون 0.5» / "Afnon 0.5", in the chosen digits. */
    String newsVersion(String version) {
        return (ar ? "أفنون " : "Afnon ") + version(version);
    }
    /** A version number in the chosen digits, with the Arabic decimal mark beside Eastern digits. */
    String version(String v) { return eastern ? d(v).replace('.', '٫') : v; }
    /**
     * Settings → What's new, newest release first: each group is a version (its heading, newsVersion), then a few
     * short lines, the same lines in the same order in both languages. Each line goes through d(), so its numbers
     * follow the digits setting. Each release puts its group on top (gh.md, release step 3).
     */
    String[][] news() {
        if (ar) return new String[][] {
            {"0.11",
                "أسبوع الطقس في الرئيسية: سبعة أيام، احتمال مطر كل يوم وكمّيته، وساعات مطر اليوم بجانب الساعة",
                "الأذان يعمل والتلفاز مطفأ: منبّه دقيق يوقظه فيرفع الصوت إلى 10 ثم يعيده كما كان",
                "سورة الكهف كل جمعة 8 صباحًا: تُشغَّل وحدها ولو كان التلفاز مطفأً، بصوت 8"},
            {"0.10",
                "كل التطبيقات: اضغط مطولًا على تطبيق ثبّته واختر إلغاء التثبيت"},
            {"0.9",
                "إعدادات الجهاز ← تحديث أفنون: يتحقّق من وجود إصدار جديد ويثبّته عند الضغط، ولا يتصل بالإنترنت وحده"},
            {"0.8.2",
                "قائمة مصادر الإدخال تبدأ بقنوات التلفاز (الريسيفر المدمج)، ولم يعد فيها مصدر AV"},
            {"0.8.1",
                "تلفاز شاومي: زر المصادر في الريموت يفتح قائمة مصادر الإدخال",
                "الأرقام الكبيرة بخط Marcellus مع الأرقام الغربية، والعدّ التنازلي ثابت لا يتحرك كل ثانية"},
            {"0.8",
                "تعديل المواقيت: كل وقت حتى 30 دقيقة قبله أو بعده، لمطابقة تقويم مسجدك",
                "التاريخ الهجري ويومه يتغيّران عند المغرب، ومعهما رمضان وتذكير سورة الكهف",
                "أم القرى: العشاء بعد المغرب بساعتين في رمضان",
                "المدن فوق خط العرض 48: الفجر والعشاء في حدود سُبع الليل من الشروق والمغرب",
                "أذانان جديدان: المسجد النبوي، وراغب مصطفى غلوش",
                "الوضع الليلي: ألوان أهدأ وأخفت للمشاهدة ليلًا، من الزر بجانب الإعدادات في الرئيسية "
                    + "أو من الإعدادات ← العرض واللغة",
                "أيقونات التطبيقات الأخرى أخفت ودافئة قليلًا في الوضع الليلي",
                "زر «المحطة» في بطاقة الإذاعة في الرئيسية",
                "من السعودية: إذاعة القرآن الكريم وإذاعة نداء الإسلام",
                "من عُمان: إذاعة القرآن الكريم",
                "المغرب: طريقة وزارة الأوقاف والشؤون الإسلامية و44 مدينة",
                "ثماني مدن أخرى في كندا منها هاليفاكس، وكوبنهاغن في الدنمارك",
                "زر «مصادر الإدخال» في الرئيسية، لأجهزة التحكم التي ليس فيها زر المصدر",
                "تلفاز TCL: زر المصدر في الريموت يُبقي شريط المصادر مفتوحًا",
                "القوائم لم تعد تقطع العنصر الأخير أو المحدد"},
            {"0.7",
                "عُمان: طريقة وزارة الأوقاف والشؤون الدينية، وإحدى عشرة مدينة أخرى",
                "إندونيسيا: 44 مدينة أخرى، وألباني في نيويورك",
                "يعود الأذان للعمل بعد أن يوقف تطبيق تنظيف أفنون",
                "لم تعد قائمة التطبيقات تعرض مداخل النظام الخاصة بالهاتف"},
            {"0.6",
                "مثبّت أفنون: ثبّت أفنون على التلفاز من هاتفك، دون حاسوب",
                "يعمل شاشةً رئيسية على Android TV وGoogle TV الأصليين",
                "لا يتوقف على تلفاز فيه أقل من أربعة تطبيقات"},
            {"0.5",
                "التنبيه قبل الصلاة بـ 5 أو 10 أو 15 أو 20 أو 30 دقيقة",
                "تذكير صوتي: «اقترب موعد صلاة …»",
                "«حان الآن موعد صلاة …» للصلاة التي أذانها متوقف",
                "تُغلق شاشة الأذان عند انتهائه، أو بعد 1 أو 5 أو 10 دقائق",
                "التاريخ الهجري أولًا، في الرئيسية ومواقيت اليوم",
                "مرجع الآية «النساء 103» بالأرقام المختارة"},
        };
        return new String[][] {
            {"0.11",
                "The week ahead on Home: seven days of weather with each day's rain chance and amount, and today's rainy hours beside the clock",
                "The adhan sounds with the TV off: an exact alarm wakes it, plays at volume 10, then puts the volume back",
                "Surat al-Kahf every Friday at 8 AM: plays by itself even with the TV off, at volume 8"},
            {"0.10",
                "All apps: hold OK on an app you installed and choose Uninstall"},
            {"0.9",
                "Device settings → Afnon updates: checks for a new version and installs it when you press OK, never online on its own"},
            {"0.8.2",
                "The Inputs list starts with TV channels (the built-in receiver), and AV is no longer in it"},
            {"0.8.1",
                "Xiaomi TVs: the remote's Input button opens the list of inputs",
                "With Western digits the big numbers are in Marcellus, and the countdown no longer shifts every second"},
            {"0.8",
                "Adjust the times: each up to 30 minutes earlier or later, to match your mosque's timetable",
                "The Hijri date and its weekday turn at Maghrib, and Ramadan and the Al-Kahf reminder with them",
                "Umm al-Qura: Isha 2 hours after Maghrib in Ramadan",
                "Cities above 48°: Fajr and Isha within a seventh of the night of sunrise and Maghrib",
                "Two new adhans: Al-Masjid an-Nabawi and Ragheb Mustafa Ghalwash",
                "Night mode: calmer, dimmer colours for watching at night, from the button beside Home's Settings or "
                    + "Settings → Display & language",
                "Other apps' icons dimmer and a little warm in night mode",
                "A Station button on Home's radio card",
                "From Saudi Arabia: Holy Quran Radio and Nida Al-Islam Radio",
                "From Oman: Holy Quran Radio",
                "Morocco: the Ministry of Habous's method and 44 cities",
                "Eight more cities in Canada, Halifax among them, and Copenhagen in Denmark",
                "An Inputs button on Home, for remotes without a Source button",
                "TCL: the remote's Source button keeps the input bar open",
                "Lists no longer cut off their last or selected item"},
            {"0.7",
                "Oman: the Ministry of Awqaf's method and eleven more Omani cities",
                "Indonesia: 44 more cities; and Albany, New York",
                "The call to prayer comes back on after a TV cleaner force-stops Afnon",
                "Phone-only system entries no longer show in the app list"},
            {"0.6",
                "Afnon Installer: set up Afnon on a TV from your phone, no computer needed",
                "Works as Home on stock Android TV and Google TV",
                "No crash on a TV with fewer than four apps"},
            {"0.5",
                "Reminders 5, 10, 15, 20 or 30 minutes before each prayer",
                "Spoken reminder: «اقترب موعد صلاة …»",
                "«حان الآن موعد صلاة …» when a prayer's adhan is off",
                "The call screen closes when the adhan ends, or after 1, 5 or 10 minutes",
                "The Hijri date first, on Home and Today's prayers",
                "The verse reference «النساء 103» in the digits you chose"},
        };
    }
    String preview() { return ar ? "العصر اليوم بهذه الإعدادات" : "Asr today with these settings"; }
    String location() { return ar ? "الموقع" : "Location"; }
    String country() { return ar ? "الدولة" : "Country"; }
    String region() { return ar ? "المنطقة" : "Region"; }
    /** Location's first step, in the order of Prefs.REGIONS. */
    String[] regions() {
        return ar ? new String[] {"الدول العربية", "آسيا", "أوروبا", "الأمريكتان", "أفريقيا", "أوقيانوسيا"}
            : new String[] {"Arab world", "Asia", "Europe", "Americas", "Africa", "Oceania"};
    }
    String locationHelp(double lat, double lng) {
        String ns = lat >= 0 ? (ar ? "ش" : "N") : (ar ? "ج" : "S");
        String ew = lng >= 0 ? (ar ? "ق" : "E") : (ar ? "غ" : "W");
        return d(String.format(java.util.Locale.US, "%.2f° %s · %.2f° %s", Math.abs(lat), ns, Math.abs(lng), ew)
            + (ar ? " · يُختار من القائمة" : " · chosen from the list"));
    }
    String place(String city, String country) { return city + (ar ? "، " : ", ") + country; }
    String method() { return ar ? "طريقة الحساب" : "Calculation method"; }
    String asrSchool() { return ar ? "مذهب العصر" : "Asr school"; }
    String asrSchoolHelp() { return ar ? "يغيّر وقت العصر فقط" : "Only changes the Asr time"; }
    String[] asrSchools() { return ar ? new String[] {"الجمهور", "الحنفي"} : new String[] {"Standard", "Hanafi"}; }
    String hijriAdjust() { return ar ? "تعديل التاريخ الهجري" : "Hijri date adjustment"; }
    String hijriToday(String date) { return (ar ? "اليوم: " : "Today: ") + date; }
    String days(int n) {
        String sign = n > 0 ? "+" : "";
        if (!ar) return d(sign + n + (Math.abs(n) == 1 ? " day" : " days"));
        return d(sign + n + (Math.abs(n) == 2 ? " يومان" : " يوم"));
    }
    String roomRow() { return roomTitle(); }
    String roomHelp() { return ar ? "لمعرفة القبلة بالنسبة لمكان جلوسك" : "So the Qibla is shown from where you sit"; }
    String notSet() { return ar ? "لم يُحدَّد" : "Not set"; }
    String remind() { return ar ? "التنبيه قبل الصلاة" : "Remind me before prayer"; }
    String remindHelp() { return ar ? "على الرئيسية وفوق الفيديو" : "On Home and over video"; }
    String[] remindChoices() {
        return ar ? new String[] {"5 د", "10 د", "15 د", "20 د", "30 د", "إيقاف"}
                  : new String[] {"5 min", "10 min", "15 min", "20 min", "30 min", "Off"};
    }
    String remindVoiceRow() { return ar ? "تذكير صوتي" : "Spoken reminder"; }
    String remindVoiceHelp() { return ar ? "«اقترب موعد صلاة …» مع التذكير" : "Says «اقترب موعد صلاة …» with the reminder"; }
    String announceRow() { return ar ? "إعلان دخول الوقت" : "Announce the time"; }
    String announceHelp() {
        return ar ? "«حان الآن موعد صلاة …» للصلاة التي أذانها متوقف" : "Says «حان الآن موعد صلاة …» when a prayer's adhan is off";
    }
    String adhanRow() { return ar ? "الأذان" : "Adhan"; }
    String adhanHelp() { return ar ? "يُشغَّل عند دخول الوقت · يمكن إيقافه لكل صلاة" : "Plays when the time begins · can be muted per prayer"; }
    String language() { return ar ? "اللغة" : "Language"; }
    String languageHelp() { return ar ? "«التلفاز» يتبع لغة التلفاز" : "“TV” follows the TV's language"; }
    String[] languages() { return new String[] {ar ? "التلفاز" : "TV", "العربية", "English"}; }
    String digits() { return ar ? "الأرقام" : "Digits"; }
    String clockRow() { return ar ? "الساعة" : "Clock"; }
    String clockHelp() { return ar ? "«التلفاز» يتبع إعداد الوقت في التلفاز" : "“TV” follows the TV's time setting"; }
    String[] clocks() { return ar ? new String[] {"التلفاز", "12 س", "24 س"} : new String[] {"TV", "12 h", "24 h"}; }
    // Night mode: Settings → Display, and the moon button beside Home's Settings.
    String nightRow() { return ar ? "الوضع الليلي" : "Night mode"; }
    String nightHelp() { return ar ? "ألوان أهدأ وأخفت للمشاهدة ليلًا" : "Calmer, dimmer colours for watching at night"; }
    String nightOn() { return ar ? "تشغيل الوضع الليلي" : "Night mode on"; }
    String nightOff() { return ar ? "إيقاف الوضع الليلي" : "Night mode off"; }
    String networkRow() { return ar ? "إعدادات الشبكة في التلفاز" : "TV network settings"; }
    String networkHelp() { return ar ? "واي فاي وإيثرنت" : "Wi-Fi and Ethernet"; }
    String deviceRow() { return ar ? "إعدادات التلفاز" : "TV settings"; }
    String deviceHelp() { return ar ? "الصورة والصوت والتطبيقات والنظام" : "Picture, sound, apps and system"; }
    // Settings → Device → Afnon updates (Updates): Afnon contacts GitHub only when OK is pressed there.
    String updateRow() { return ar ? "تحديث أفنون" : "Afnon updates"; }
    String updateHelp(int state, int failure, String current, String latest) {
        String now = version(current);
        switch (state) {
            case Updates.LATEST: return ar ? "الإصدار " + now + " هو الأحدث" : "Version " + now + " is the latest";
            case Updates.AVAILABLE: return ar ? "الإصدار " + now + sep() + "الإصدار " + version(latest) + " متاح"
                : "Version " + now + sep() + version(latest) + " is out";
            case Updates.DOWNLOADING:
            case Updates.INSTALLING: return ar ? "يعود أفنون وحده بعد التثبيت" : "Afnon comes back by itself once installed";
            case Updates.NOT_ALLOWED: return ar ? "شغّل إعداد أفنون مرة أخرى للسماح بالتحديث" : "Run Afnon's setup again to allow updates";
            case Updates.FAILED:
                if (failure == Updates.OFFLINE) return ar ? "تعذّر الوصول إلى GitHub، تحقّق من الإنترنت" : "Couldn't reach GitHub; check the internet";
                if (failure == Updates.DOWNLOAD) return ar ? "انقطع التنزيل" : "The download stopped";
                return ar ? "رفض التلفاز تثبيت التحديث" : "The TV refused the update";
            default: return ar ? "الإصدار " + now + sep() + "يتصل بـ GitHub فقط عند الضغط على OK"
                : "Version " + now + sep() + "contacts GitHub only when you press OK";
        }
    }
    String updateValue(int state, int percent, String latest) {
        switch (state) {
            case Updates.CHECKING: return ar ? "جارٍ التحقّق…" : "Checking…";
            case Updates.LATEST: return ar ? "محدَّث" : "Up to date";
            case Updates.AVAILABLE: return ar ? "تحديث إلى " + version(latest) : "Update to " + version(latest);
            case Updates.DOWNLOADING: return d((ar ? "جارٍ التنزيل " : "Downloading ") + percent) + (eastern ? "٪" : "%");
            case Updates.INSTALLING: return ar ? "جارٍ التثبيت…" : "Installing…";
            case Updates.FAILED:
            case Updates.NOT_ALLOWED: return ar ? "حاول مجددًا" : "Try again";
            default: return ar ? "تحقّق" : "Check";
        }
    }
    String hintMove() { return ar ? "▲▼  تنقل" : "▲▼  Move"; }
    String hintChange() { return ar ? "◀▶  تغيير القيمة" : "◀▶  Change value"; }
    String hintChoose() { return ar ? "OK  اختيار" : "OK  Choose"; }
    String hintBackMenu() { return ar ? "رجوع  القائمة" : "Back  Menu"; }
    String hintEdit() { return ar ? "OK  تعديل" : "OK  Edit"; }
    String hintSwitch() { return ar ? "OK  تشغيل/إيقاف" : "OK  On/Off"; }
    String hintSave() { return ar ? "OK  حفظ" : "OK  Save"; }
    String hintBackCancel() { return ar ? "رجوع  إلغاء" : "Back  Cancel"; }
    String saved() { return ar ? "✓  تم الحفظ" : "✓  Saved"; }
    String qibla() { return ar ? "القبلة" : "QIBLA"; }
    String north() { return ar ? "الشمال ▲" : "▲ North"; }
    String qiblaHint() { return ar ? "وجّه الشمال على البوصلة نحو الشمال الحقيقي" : "Line up the compass north with true north"; }
    String bellToggle() { return ar ? "تشغيل/إيقاف الأذان لهذه الصلاة" : "Adhan on/off for this prayer"; }
    String hintBackHome() { return ar ? "رجوع  الرئيسية" : "Back  Home"; }
    String bell(boolean on) { return ar ? (on ? "الأذان مفعّل" : "الأذان متوقف") : (on ? "Adhan on" : "Adhan off"); }
    String rowNow() { return ar ? "الآن" : "now"; }
    /** Sunrise is masculine in Arabic (الشروق مضى); the prayers are feminine (الصلاة مضت). */
    String passed(boolean sunrise) { return ar ? (sunrise ? "مضى" : "مضت") : "passed"; }
    String in(String duration) { return d(ar ? "بعد " + duration : "in " + duration); }

    /** "South-east · from Cairo" for a bearing in degrees from true north. */
    String qiblaDirection(double bearing) {
        return octant(bearing) + (ar ? " · من " : " · from ") + city();
    }

    String octant(double bearing) {
        String[] names = ar ? new String[] {"شمال", "شمال شرق", "شرق", "جنوب شرق", "جنوب", "جنوب غرب", "غرب", "شمال غرب"}
                            : new String[] {"North", "North-east", "East", "South-east", "South", "South-west", "West", "North-west"};
        return names[sector(bearing)];
    }

    /**
     * Where the Qibla is for someone facing the TV, from its angle clockwise from straight ahead. Right and left
     * are the viewer's own, so they never mirror with the layout.
     */
    String qiblaRelative(double clockwise) {
        String[] where = ar
            ? new String[] {"أمامك", "أمامك إلى اليمين", "على يمينك", "خلفك إلى اليمين", "خلفك", "خلفك إلى اليسار", "على يسارك", "أمامك إلى اليسار"}
            : new String[] {"ahead of you", "ahead, to your right", "to your right", "behind, to your right", "behind you",
                            "behind, to your left", "to your left", "ahead, to your left"};
        return (ar ? "القبلة " : "Qibla is ") + where[sector(clockwise)];
    }

    /** "North-west · 320°". */
    String bearingLabel(int degrees) { return d(octant(degrees) + " · " + degrees + "°"); }

    String facingLine(int facing) { return (ar ? "تجلس مواجهًا: " : "You face: ") + bearingLabel(facing); }
    String tvMarker() { return ar ? "التلفاز ▲" : "▲ TV"; }
    String roomButton(boolean set) { return ar ? (set ? "تغيير اتجاه الغرفة" : "حدّد اتجاه الغرفة") : (set ? "Change room direction" : "Set room direction"); }
    String roomTitle() { return ar ? "اتجاه الغرفة" : "Room direction"; }
    String roomTip() {
        return ar ? "قف مواجهًا للتلفاز، وافتح تطبيق البوصلة في هاتفك وأمسكه مستويًا أمامك، ثم اضبط الرقم هنا على ما تقرؤه. يكفي ذلك مرة واحدة ما دام التلفاز في مكانه."
                  : "Stand facing the TV, open the compass app on your phone and hold it flat in front of you, then set the number here to what it reads. Once is enough while the TV stays where it is.";
    }
    String roomKeys() { return ar ? "◀ ▶  ٥°     ▲ ▼  ٤٥°     OK  حفظ     رجوع  إلغاء" : "◀ ▶  5°     ▲ ▼  45°     OK  Save     Back  Cancel"; }
    String hintQibla() { return ar ? "◀  القبلة" : "▶  Qibla"; }
    String hintTimes() { return ar ? "▶  المواقيت" : "◀  Times"; }

    private static int sector(double degrees) {
        return (int) Math.round(((degrees % 360) + 360) % 360 / 45) % 8;
    }

    /** Fajr, Sunrise, Dhuhr, Asr, Maghrib, Isha. */
    String[] prayerNames() {
        return ar ? new String[] {"الفجر", "الشروق", "الظهر", "العصر", "المغرب", "العشاء"}
                  : new String[] {"Fajr", "Sunrise", "Dhuhr", "Asr", "Maghrib", "Isha"};
    }

    String[] hijriMonths() {
        return ar ? new String[] {"محرم", "صفر", "ربيع الأول", "ربيع الآخر", "جمادى الأولى", "جمادى الآخرة",
                                  "رجب", "شعبان", "رمضان", "شوال", "ذو القعدة", "ذو الحجة"}
                  : new String[] {"Muharram", "Safar", "Rabi' al-Awwal", "Rabi' al-Thani", "Jumada al-Ula",
                                  "Jumada al-Akhirah", "Rajab", "Sha'ban", "Ramadan", "Shawwal", "Dhu al-Qadah",
                                  "Dhu al-Hijjah"};
    }

    String hijriSuffix() { return ar ? " هـ" : " AH"; }

    // Fork features (Brisbane build)

    String iqamaRow() { return ar ? "الإقامة بعد الأذان" : "Iqama after the adhan"; }
    String iqamaHelp() { return ar ? "عدّاد هادئ على شاشة الأذان، ثم أذكار بعد الصلاة" : "A calm countdown on the call screen, then the after-prayer adhkar"; }
    /** In the order of the row's minutes: 0 (off), 5, 10, 15, 20. */
    String[] iqamaChoices() {
        return ar ? new String[] {"بدون", "5 د", "10 د", "15 د", "20 د"} : new String[] {"Off", "5 min", "10 min", "15 min", "20 min"};
    }
    String iqamaIn() { return ar ? "الإقامة بعد" : "IQAMA IN"; }
    String adhkarTitle() { return ar ? "أذكار بعد الصلاة" : "After-prayer adhkar"; }

    String dreamRow() { return ar ? "شاشة التوقف" : "Screensaver"; }
    String dreamHelp() { return ar ? "صور العائلة من مجلد AfnanPhotos على التلفاز، وشريط الصلاة أسفلها دائمًا" : "Family photos from the AfnanPhotos folder on the TV, the prayer strip always below"; }
    /** In the order of the row's values: false (prayer), true (photos). */
    String[] dreamChoices() {
        return ar ? new String[] {"الصلاة", "صور العائلة"} : new String[] {"Prayer", "Family photos"};
    }

    String gradingRow() { return ar ? "ألوان أوقات الصلاة" : "Prayer-time colours"; }
    String gradingHelp() { return ar ? "خلفية البيت تتدرج مع كل وقت: ذهبي للفجر، وأزرق للنهار، وكهرماني للمغرب، وليلي للعشاء" : "The home background grades with each prayer: gold at Fajr, blue by day, amber at Maghrib, deep night at Isha"; }

    String weatherRow() { return ar ? "طقس اليوم" : "Today's weather"; }
    String weatherHelp() { return ar ? "الحرارة واحتمال المطر بجانب الساعة، من Open-Meteo لمدينتك" : "Temperature and rain chance beside the clock, from Open-Meteo for your city"; }
    /** "24° · Rain 30%"; rain -1 leaves the rain part out. Digits are the caller's (the row applies d()). */
    String weatherLine(int temp, int rain) {
        String s = temp + "°";
        if (rain >= 0) s += ar ? " · المطر " + rain + "٪" : " · Rain " + rain + "%";
        return s;
    }

    /**
     * "Rain 2 PM–5 PM": today's rainy hours for the weather strip (Weather.rainFrom/rainTo, the first rainy
     * hour and the hour it stops). The digits are the caller's (the strip applies d()).
     */
    String rainWindow(int from, int to, boolean h24) {
        return (ar ? "المطر " : "Rain ") + hourLabel(from, h24) + "–" + hourLabel(to, h24);
    }

    private String hourLabel(int hour, boolean h24) {
        if (h24) return String.format(java.util.Locale.US, "%02d:00", hour % 24);
        int h = hour % 12;
        if (h == 0) h = 12;
        return h + " " + ampm(hour % 24 < 12);
    }

    /** One hour of Home's hourly strip ("3 PM"); the strip applies d(). */
    String hourName(int hour, boolean h24) { return hourLabel(hour, h24); }

    /** The week panel's title for the place the forecast is for ("Greenbank Weather — This Week"). */
    String weekTitle(String place) { return ar ? "طقس " + place + " — هذا الأسبوع" : place + " Weather — This Week"; }

    /** The hourly strip's label ("Today — Hourly"). */
    String hourlyTitle() { return ar ? "اليوم — بالساعة" : "Today — Hourly"; }

    /** The hourly strip's label on a day that is not today ("Saturday — Hourly"). */
    String hourlyTitle(String dayName) { return ar ? dayName + " — بالساعة" : dayName + " — Hourly"; }

    /** "Rain starts 3 PM — stops 6 PM": the pill over Home's hourly strip. Digits are the caller's. */
    String rainStartsStops(int from, int to, boolean h24) {
        return ar ? "المطر يبدأ " + hourLabel(from, h24) + " — ويقف " + hourLabel(to, h24)
                  : "Rain starts " + hourLabel(from, h24) + " — stops " + hourLabel(to, h24);
    }

    /** The hourly pill on a dry day. */
    String noRainToday() { return ar ? "لا مطر اليوم" : "No rain today"; }

    /** The hourly pill on a dry day that is not today. */
    String noRainDay() { return ar ? "لا مطر" : "No rain"; }

    /** Home's world clocks, west to east: Cairo, Madinah, Amman, Dubai, Perth. */
    String[] worldNames() {
        return ar ? new String[] {"القاهرة", "المدينة", "عمّان", "دبي", "بيرث"}
                  : new String[] {"Cairo", "Madinah", "Amman", "Dubai", "Perth"};
    }

    /** The important-dates line: the next occasion and its countdown ("Eid · in 12 days", "… · today"). */
    String occasion(String name, int days) {
        if (days <= 0) return name + (ar ? " · اليوم" : " · today");
        if (days == 1) return name + (ar ? " · بكرة" : " · tomorrow");
        return name + (ar ? " · بعد " + days + " يوم" : " · in " + days + " days");
    }

    /** Home's important-dates rail: its title. */
    String datesTitle() { return ar ? "تواريخ مهمة" : "Important dates"; }

    /** The rail's Islamic occasions, worked out from the Hijri calendar. */
    String ramadanBegins() { return ar ? "بداية رمضان" : "Ramadan begins"; }
    String eidFitr() { return ar ? "عيد الفطر" : "Eid al-Fitr"; }
    String eidAdha() { return ar ? "عيد الأضحى" : "Eid al-Adha"; }

    /** The rail's mark on a Hijri occasion's date: from the calendar, so the moon has the last word. */
    String expectedTag() { return ar ? "متوقع" : "expected"; }

    /** The rail's and the prayer card's mark on a one-shot muted prayer (build-12): its next call is off. */
    String mutedTag() { return ar ? "\u0635\u0627\u0645\u062a" : "Muted"; }

    /** The 15-minute reminder's second line (build-12): the prayer is a quarter hour away. */
    String reminderIn() { return ar ? "\u0628\u0639\u062f 15 \u062f\u0642\u064a\u0642\u0629" : "in 15 minutes"; }

    /** The rain window's first span (build-12): "Rain 15:00 \u2192 18:00". The digits are the caller's. */
    String rainSpan(int from, int to, boolean h24) {
        return (ar ? "\u0627\u0644\u0645\u0637\u0631 " : "Rain ") + hourLabel(from, h24) + " \u2192 " + hourLabel(to, h24);
    }

    /** A further rain span the same day, the word not repeated: "13:00 \u2192 19:00". */
    String rainSpanMore(int from, int to, boolean h24) {
        return hourLabel(from, h24) + " \u2192 " + hourLabel(to, h24);
    }

    /** A dry day on the rain line (build-12). */
    String noRainExpected() { return ar ? "\u0644\u0627 \u0645\u0637\u0631 \u0645\u062a\u0648\u0642\u0639" : "No rain expected"; }

    /** The UV index's band, for the panel header and the day cards (build-12). */
    String uvCategory(int uv) {
        if (uv < 3) return ar ? "\u0645\u0646\u062e\u0641\u0636" : "Low";
        if (uv < 6) return ar ? "\u0645\u0639\u062a\u062f\u0644" : "Moderate";
        if (uv < 8) return ar ? "\u0639\u0627\u0644\u064d" : "High";
        if (uv < 11) return ar ? "\u0639\u0627\u0644\u064d \u062c\u062f\u0627\u064b" : "Very High";
        return ar ? "\u0634\u062f\u064a\u062f" : "Extreme";
    }

    /** The day card's UV line (build-12): "UV 8 \u00b7 Very High". */
    String uvDay(int uv) { return "UV " + uv + sep() + uvCategory(uv); }

    /** The header's current UV (build-12): "UV 6 High". */
    String uvNow(int uv) { return "UV " + uv + " " + uvCategory(uv); }

    /** The US air-quality index's band (build-12): the header shows the word only. */
    String aqiCategory(int aqi) {
        if (aqi <= 50) return ar ? "\u062c\u064a\u062f" : "Good";
        if (aqi <= 100) return ar ? "\u0645\u0639\u062a\u062f\u0644" : "Moderate";
        return ar ? "\u0633\u064a\u0626" : "Poor";
    }

    /** The header's air line (build-12): "Air Good". */
    String airNow(int aqi) { return (ar ? "\u0627\u0644\u0647\u0648\u0627\u0621 " : "Air ") + aqiCategory(aqi); }

    /** The header's current humidity (build-13): "Humidity 62%". */
    String humNow(int pct) { return (ar ? "\u0627\u0644\u0631\u0637\u0648\u0628\u0629 " : "Humidity ") + pct + (ar ? "\u066a" : "%"); }

    /** The compass point a wind direction in degrees names (build-13). */
    String compass(int deg) {
        String[] en = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
        String[] eg = {"\u0634\u0645\u0627\u0644", "\u0634\u0645\u0627\u0644 \u0634\u0631\u0642", "\u0634\u0631\u0642", "\u062c\u0646\u0648\u0628 \u0634\u0631\u0642",
            "\u062c\u0646\u0648\u0628", "\u062c\u0646\u0648\u0628 \u063a\u0631\u0628", "\u063a\u0631\u0628", "\u0634\u0645\u0627\u0644 \u063a\u0631\u0628"};
        int i = (int) Math.round((((deg % 360) + 360) % 360) / 45.0) % 8;
        return ar ? eg[i] : en[i];
    }

    /** The header's current wind (build-13): "Wind 18 km/h NE"; no direction when the feed gave none. */
    String windNow(int kmh, int deg) {
        String s = (ar ? "\u0627\u0644\u0631\u064a\u0627\u062d " : "Wind ") + kmh + (ar ? " \u0643\u0645/\u0633" : " km/h");
        return deg < 0 ? s : s + " " + compass(deg);
    }

    /** The severe-weather warnings (build-13), read straight off the feed's own codes (95/96/99). */
    String stormToday() { return ar ? "\u26a0 \u0639\u0648\u0627\u0635\u0641 \u0631\u0639\u062f\u064a\u0629 \u0627\u0644\u064a\u0648\u0645" : "\u26a0 Thunderstorm today"; }
    String stormTomorrow() { return ar ? "\u26a0 \u0639\u0648\u0627\u0635\u0641 \u0631\u0639\u062f\u064a\u0629 \u063a\u062f\u064b\u0627" : "\u26a0 Thunderstorm tomorrow"; }
    String hailToday() { return ar ? "\u26a0 \u0627\u062d\u062a\u0645\u0627\u0644 \u0628\u064e\u0631\u064e\u062f \u0627\u0644\u064a\u0648\u0645" : "\u26a0 Hail possible today"; }
    String hailTomorrow() { return ar ? "\u26a0 \u0627\u062d\u062a\u0645\u0627\u0644 \u0628\u064e\u0631\u064e\u062f \u063a\u062f\u064b\u0627" : "\u26a0 Hail possible tomorrow"; }

    /** What OK does on a held prayer card (build-12): mute that prayer's next call, or give it back. */
    String muteHint(String name, boolean muted) {
        return ar ? (muted ? "\u062a\u0634\u063a\u064a\u0644 \u0623\u0630\u0627\u0646 " + name + " \u0627\u0644\u0642\u0627\u062f\u0645" : "\u0643\u062a\u0645 \u0623\u0630\u0627\u0646 " + name + " \u0627\u0644\u0642\u0627\u062f\u0645")
                  : (muted ? "Unmute " + name : "Mute " + name + " once");
    }

    /** The rail's countdown on its own: "today", "tomorrow", "in 62 days". */
    String countdown(int days) {
        if (days <= 0) return ar ? "اليوم" : "today";
        if (days == 1) return ar ? "بكرة" : "tomorrow";
        return ar ? "بعد " + days + " يوم" : "in " + days + " days";
    }

    String kahfRow() { return ar ? "سورة الكهف صباح الجمعة" : "Surat al-Kahf on Friday morning"; }
    String kahfHelp() {
        return ar ? "تُشغَّل وحدها كل جمعة 8 صباحًا ولو كان التلفاز مطفأً، بصوت هادئ ثم يعود الصوت كما كان"
                  : "Plays by itself every Friday at 8 AM, even with the TV off, at a gentle volume, then puts the volume back";
    }
    String kahfTitle() { return ar ? "سورة الكهف" : "Surat al-Kahf"; }
    /** The Friday recording's reciter (KahfActivity's DEFAULT_URL). */
    String kahfReciter() { return ar ? "مشاري راشد العفاسي" : "Mishary Rashid Alafasy"; }

    String starsRow() { return ar ? "نجوم الصلاة" : "Prayer stars"; }
    String starsTitle() { return ar ? "نجوم الصلاة اليوم" : "Today's prayer stars"; }
    String starsWeek() { return ar ? "هذا الأسبوع" : "This week"; }
    /** "3/5" for the child's badge; digits are the caller's (the screen applies d()). */
    String starsCount(int n) { return n + "/5"; }
}
