package com.clipstudio.local;

/**
 * Hebrew and Aramaic words written in Spanish letters (fonética) that always start with a capital letter in
 * subtitles and documents. Words that are also everyday Spanish (dan, bar, mal, jala, sal…) are left out on purpose,
 * so normal sentences are never touched. Accents follow the usual Sephardic spelling in Mexico.
 */
final class FoneticTerms {
    private FoneticTerms() { }

    static final String[] ALL = {
            // God and holiness
            "Hashem", "Elokim", "Elokenu", "Hakadosh Baruj Hu", "Ribonó Shel Olam", "Shejiná", "Baruj Hashem", "Bezrat Hashem",
            "Im Yirtzé Hashem", "Jas Veshalom", "Hashem Yitbaraj", "Kidush Hashem", "Jilul Hashem", "Ahabat Hashem", "Yirat Shamáyim",
            "Yirá", "Kedushá", "Tahará", "Tumá", "Shalom", "Emet",

            // Torah and books
            "Torá", "Torat Moshé", "Tanaj", "Jumash", "Talmud", "Talmud Bablí", "Yerushalmí", "Guemará", "Mishná", "Mishnayot",
            "Midrash", "Midrash Rabá", "Zóhar", "Kabalá", "Tehilim", "Mishlé", "Kohélet", "Shir Hashirim", "Iyob", "Daniel",
            "Neviim", "Ketubim", "Haftará", "Sefer", "Sefarim", "Sidur", "Majzor", "Hagadá", "Meguilá", "Meguilat Ester",
            "Shulján Aruj", "Mishná Berurá", "Kitzur Shulján Aruj", "Ben Ish Jai", "Kaf Hajaim", "Yalkut Yosef", "Mesilat Yesharim",
            "Jobot Halebabot", "Pirké Abot", "Abot", "Tosafot", "Rashi", "Targum", "Onkelos", "Sifrá", "Sifré", "Tosefta",
            "Halajá", "Halajot", "Agadá", "Pshat", "Drash", "Remez", "Sod", "Parashá", "Perashá", "Parashat", "Perashat", "Perashat Hashabúa",

            // Sages and commentators
            "Rambam", "Ramban", "Rashbá", "Ritbá", "Rif", "Rosh", "Tur", "Bet Yosef", "Ibn Ezra", "Abarbanel", "Or Hajaim",
            "Baal Haturim", "Kli Yakar", "Sforno", "Malbim", "Alshij", "Shlá", "Maharal", "Maharshá", "Arizal", "Ramjal", "Jidá",
            "Ben Ish Jai", "Baal Shem Tob", "Jafetz Jaim", "Jazón Ish", "Steipler", "Gaón de Vilna", "Rab Ovadia Yosef",
            "Rabí Akiva", "Rabí Shimón bar Yojái", "Rabí Meír", "Rabí Yehudá Hanasí", "Rabí Eliezer", "Rabí Yojanán", "Hilel",
            "Shamai", "Rabán Gamliel", "Onkelos", "Rabenu Yoná", "Rabenu Bajyé", "Rabenu Tam", "Saadiá Gaón", "Jajam",
            "Jajamim", "Jazal", "Tanaim", "Amoraim", "Rishonim", "Ajaronim", "Gueonim", "Gaón", "Rabí", "Rab", "Rabanim",
            "Rabenu", "Morenu", "Shlita", "Zatzal", "Zijronó Librajá",

            // Patriarchs, people of the Torah
            "Abraham Abinu", "Abinu", "Itzjak", "Yaakob", "Yaakov", "Israel", "Moshé", "Moshé Rabenu", "Aharón", "Miriam",
            "Yehoshúa", "Kalev", "Shemuel", "Shaúl", "David Hamélej", "Shelomó", "Shelomó Hamélej", "Eliyahu", "Eliyahu Hanabí",
            "Elishá", "Yeshayahu", "Yirmeyahu", "Yejezkel", "Yoná", "Mordejai", "Ester", "Sará", "Sará Imenu", "Ribká", "Rajel",
            "Leá", "Imahot", "Abot Hakedoshim", "Yosef", "Yosef Hatzadik", "Yehudá", "Biniamín", "Reubén", "Shimón", "Leví",
            "Isajar", "Zebulún", "Naftalí", "Asher", "Efráyim", "Menashé", "Noaj", "Javá", "Kayin", "Hébel", "Bilam", "Balak",
            "Kóraj", "Pinjás", "Yitró", "Tzipora", "Hamán", "Paró", "Nebujadnetzar", "Amalek", "Yishmael", "Esav", "Labán",
            "Betuel", "Eliezer", "Najshón", "Batia", "Yojebed", "Debora", "Jana", "Rut", "Boaz", "Naomí",

            // People and roles
            "Kohen", "Kohanim", "Kohen Gadol", "Leviim", "Navi", "Nabí", "Neviim", "Tzadik", "Tzadikim", "Tzadeket", "Rashá",
            "Reshaim", "Baal Teshubá", "Baalé Teshubá", "Jasid", "Jasidim", "Talmid", "Talmidim", "Talmid Jajam", "Abrej",
            "Avrej", "Abrejim", "Bajur", "Bajurim", "Rosh Yeshibá", "Mashguíaj", "Melamed", "Jazán", "Gabay", "Shamash",
            "Mohel", "Sofer", "Shojet", "Dayán", "Dayanim", "Ger", "Guer", "Guerim", "Goy", "Goyim", "Am Israel", "Bené Israel",
            "Kehilá", "Kehilot", "Minián", "Jatán", "Kalá", "Mejutanim", "Shadján", "Abelim", "Yatom",

            // Places
            "Eretz Israel", "Yerushaláyim", "Tzión", "Har Habáyit", "Kotel", "Kotel Hamaarabí", "Bet Hamikdash", "Mishkán",
            "Kodesh Hakodashim", "Har Sinái", "Mitzráyim", "Babel", "Hebrón", "Mearat Hamajpelá", "Tzefat", "Tiberia", "Bené Berak",
            "Yeshibá", "Yeshibot", "Kolel", "Bet Hakeneset", "Bet Midrash", "Mikvé", "Gan Eden", "Guehinam", "Olam Hazé",
            "Olam Habá", "Galut", "Gueulá", "Bet Din",

            // Holidays and months
            "Shabat", "Shabat Kodesh", "Erev Shabat", "Motzaé Shabat", "Rosh Jódesh", "Rosh Hashaná", "Yom Kipur", "Yamim Noraim",
            "Aseret Yemé Teshubá", "Sucot", "Sucá", "Sheminí Atzéret", "Simjat Torá", "Hoshaná Rabá", "Janucá", "Purim", "Pesaj",
            "Jol Hamoed", "Shavuot", "Tishá Beab", "Tu Bishbat", "Tu Beab", "Lag Baómer", "Sefirat Haómer", "Ómer", "Selijot",
            "Yom Tob", "Yom Tov", "Yamim Tobim", "Jag", "Jaguim", "Tishré", "Jeshván", "Kislev", "Tebet", "Shebat", "Adar",
            "Nisán", "Iyar", "Siván", "Tamuz", "Elul", "Ben Hametzarim", "Tzom Guedaliá", "Asará Betebet", "Taanit Ester",

            // Prayer and blessings
            "Tefilá", "Tefilot", "Shajarit", "Minjá", "Arbit", "Maarib", "Musaf", "Neilá", "Shemá", "Shemá Israel", "Amidá",
            "Shemoné Esré", "Kadish", "Kedushá", "Hallel", "Tajanún", "Ashré", "Alenu", "Modé Aní", "Birkat Hamazón", "Birkot Hashajar",
            "Berajá", "Berajot", "Kidush", "Havdalá", "Netilat Yadáyim", "Kavaná", "Amén Yehé Shemé Rabá", "Pesuké Dezimrá",
            "Selijá", "Vidui", "Tikún Jatzot", "Kriat Shemá", "Birkat Kohanim", "Mi Sheberaj", "Hashkabá", "Azkará", "Tehilá",

            // Commandments and practice
            "Mitzvá", "Mitzvot", "Aberá", "Aberot", "Teshubá", "Tzedaká", "Jésed", "Jasadim", "Gemilut Jasadim", "Bikur Jolim",
            "Hajnasat Orjim", "Kibud Ab Vaem", "Kibud Av Vaem", "Talmud Torá", "Limud Torá", "Bitul Torá", "Jinuj", "Shemirat Halashón",
            "Lashón Hará", "Rejilut", "Onaat Debarim", "Ahabat Israel", "Ahabat Jinam", "Sinat Jinam", "Shalom Bait", "Tikún Olam",
            "Kashrut", "Kasher", "Kosher", "Taref", "Basar Bejalab", "Jalab Israel", "Pat Israel", "Shejitá", "Melajá", "Muktzé",
            "Eruv", "Shomer Shabat", "Oneg Shabat", "Seudá", "Seudat Shelishit", "Melavé Malká", "Jalá", "Matzá", "Matzot", "Maror",
            "Seder", "Afikomán", "Jametz", "Kitniyot", "Lulab", "Etrog", "Hadasim", "Arabot", "Shofar", "Tekiot", "Tefilín", "Talit",
            "Tzitzit", "Kipá", "Mezuzá", "Ner Shabat", "Nerot", "Janukiá", "Meguilá", "Mishlóaj Manot", "Matanot Laebionim",
            "Brit Milá", "Pidyón Habén", "Bar Mitzvá", "Bat Mitzvá", "Jupá", "Ketubá", "Sheva Berajot", "Kidushín", "Guet",
            "Shivá", "Shloshim", "Neshamá", "Hesped", "Tahará", "Mikvé", "Nidá", "Taharat Hamishpajá",

            // Ideas of the soul, faith and character
            "Emuná", "Bitajón", "Hashgajá", "Hashgajá Pratit", "Hishtadlut", "Nisim", "Nes", "Segulá", "Segulot", "Zejut", "Zejuyot",
            "Mazal", "Mazal Tov", "Mazal Tob", "Tov", "Tob", "Umetiv", "Umetib", "Hatob Vehametib", "Nefesh", "Rúaj", "Yetzer Hará",
            "Yetzer Hatob", "Yetzer Hatov", "Midá", "Midot", "Anavá", "Gaavá", "Kaás", "Kiná", "Taavá", "Kabod", "Simjá", "Menujá",
            "Yisurim", "Kapará", "Kaparot", "Tikún", "Tikunim", "Guilgul", "Jojmá", "Biná", "Daat", "Jésed", "Guevurá", "Tiferet",
            "Nétzaj", "Hod", "Yesod", "Maljut", "Kéter", "Sefirot", "Ahabá", "Yirá", "Deveikut", "Shlemut", "Ratzón",
            "Jen", "Rajamim", "Din", "Jesed Vejesed", "Zerizut", "Savlanut", "Kedushat Haguf", "Shemirat Haenáyim", "Tzeniut",
            "Mashíaj", "Yemot Hamashíaj", "Tejiat Hametim", "Yetziat Mitzráyim", "Matán Torá", "Kabalat Hatorá", "Lujot",
            "Aseret Hadibrot", "Eguel Hazahab", "Mabul", "Migdal Babel", "Akedat Itzjak", "Krivat Yam Suf", "Yam Suf", "Mán",
            "Korbán", "Korbanot", "Ketoret", "Menorá", "Aron Hakodesh", "Sanhedrín", "Jurbán", "Jurbán Habáyit",

            // Weekly portions
            "Bereshit", "Noaj", "Lej Lejá", "Vayerá", "Jayé Sará", "Toldot", "Vayetzé", "Vayishlaj", "Vayeshev", "Mikets",
            "Vayigash", "Vayejí", "Shemot", "Vaerá", "Beshalaj", "Yitró", "Mishpatim", "Terumá", "Tetzavé", "Ki Tisá", "Vayakhel",
            "Pekudé", "Vayikrá", "Tzav", "Sheminí", "Tazría", "Metzorá", "Ajaré Mot", "Kedoshim", "Emor", "Behar", "Bejukotai",
            "Bamidbar", "Nasó", "Behaalotejá", "Shelaj", "Shelaj Lejá", "Jukat", "Pinjás", "Matot", "Masé", "Debarim", "Vaetjanán",
            "Ekeb", "Reé", "Shoftim", "Ki Tetzé", "Ki Tabó", "Nitzabim", "Vayélej", "Haazinu", "Vezot Haberajá",
    };
}
