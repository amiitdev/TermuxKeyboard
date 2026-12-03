package com.amiitdev.termuxkeyboard

import android.content.Context
import java.util.Locale

/**
 * Tiny on-device word suggestion engine.
 *
 * Combines prefix lookup (English / हिंदी / Hinglish), personal learned words,
 * a bundled ~2.5 MB next-word n-gram model, and tappable autocorrect.
 * No network, no large model, no changes to how keys commit text.
 */
class SuggestionEngine(context: Context) {

    companion object {
        private const val PREFS = "keyboard_suggestions"
        private const val KEY_ENABLED = "enabled"
        private const val MAX_LOOKBACK = 160

        private const val COMMON_WORDS = """
                        the be to of and a in that have I it for not on with he as you do at this but his by from
            they we say her she or an will my one all would there their what so up out if about who
            get which go me when make can like time no just him know take people into year your good
            some could them see other than then now look only come its over think also back after use
            two how our work first well way even new want because any these give day most us
            is are was were been being has had does did doing said says
            i'm i've don't didn't can't won't it's you're we're they're that's
            hello hi hey yes yeah no okay ok thanks thank please sorry welcome goodbye bye
            my your his her its our their name email phone number address home work here there
            where when why who how what which whose
            want need like love hate know think believe feel hope wish try keep give take get make
            go come run walk talk say speak tell ask answer read write type open close send receive
            call text message email search find look watch see hear listen eat drink sleep wake
            sit stand drive ride fly buy sell pay cost spend save start stop begin end finish
            help use work play learn teach study read write count check test move change turn
            wait leave arrive return stay live die win lose meet greet thank congratulate
            good bad great excellent amazing awesome nice wonderful terrible awful fine okay
            big small large little tiny huge big short long tall high low fast slow quick
            hot cold warm cool new old young fresh clean dirty dry wet heavy light hard soft
            easy difficult simple complex happy sad angry glad sorry tired busy free ready
            rich poor cheap expensive valuable important useful useless possible impossible
            real true false right wrong correct wrong left right front back top bottom
            first second third last next previous another other same different best worst
            better worse more less most least much many few several some any all every each
            today tomorrow yesterday now then soon later always never often sometimes rarely
            morning afternoon evening night day week month year minute hour second time date
            monday tuesday wednesday thursday friday saturday sunday
            january february march april may june july august september october november december
            one two three four five six seven eight nine ten eleven twelve twenty thirty
            hundred thousand million first second third
            red blue green yellow black white orange purple pink brown grey gray gold silver
            coffee tea water milk juice beer wine food bread rice pasta pizza apple banana
            computer phone laptop keyboard mouse screen tablet camera printer internet wifi
            file folder document image photo video music audio song app software hardware
            code program script command terminal shell server database network password login
            user admin account profile settings menu button link page website blog article
            word text letter number line paragraph sentence language english hindi spanish
            french german japanese arabic italian portuguese russian hungarian
            friend family mother father sister brother son daughter parent child children
            husband wife partner baby dog cat bird fish animal pet
            doctor nurse teacher student professor engineer lawyer driver pilot chef
            job career office business company manager team project meeting task
            money cash bank card price bill bill receipt wallet payment
            car bus train plane bike bicycle road street city town village country world
            house home room kitchen bedroom bathroom door window table chair bed sofa
            shirt pants dress shoes hat jacket coat bag box bottle cup plate spoon knife
            termux android linux ubuntu windows macos phone battery charging
            yes no maybe sure definitely probably perhaps actually basically
            because although however therefore moreover otherwise besides instead
            again still yet already almost enough rather quite very too also just
            please thanks welcome sorry congratulations happy birthday merry christmas
            good morning good night see you take care get well
            a an the this that these those my your his her its our their
            above below inside outside between among across through during before after
            here there everywhere somewhere anywhere nowhere
            up down left right forward backward upward downward
            yes yeah yep nope nah okay ok sure
            what what's whats where where's when when's why why's how how's who who's
            can could shall should will would may might must
            am is are was were be been being
            have has had having do does did done
            i me my mine myself you your yours yourself he him his himself
            she her hers herself it its itself we us our ours ourselves
            they them their theirs themselves
            a lot lots plenty lots of kind sort type way
            keep keep in touch make sense no problem never mind
            actually really seriously honestly obviously clearly
            let's lets let me let us give me show me tell me
            how are you how do you do what's up whats up
            good bye goodbye see you later talk to you later
            abs absolute accept access account across action active actual add address admin
            advice after again agent agree ahead air alert all allow alone along always
            amount android answer any app appear apple apply around arrive art ask asset
            assistant attach attack attempt attention audio auto available avoid await
            back background bad balance bank base basic battery beautiful become before
            begin behavior behind believe below best better between beyond big binary bit
            black block blue board body book boot border bottle bottom box brain branch
            break brief bright bring broad browser build button buy byte cache call camera
            cancel card care case cash cast center central change charge chat check chess
            child choice choose church circle city class clear click client close cloud
            code coffee color column comment common computer condition connect contact
            content continue control convert cook copy correct cost create credit cross
            current cursor custom cut cycle daily dark data date day debug default delete
            demo design detail device dictionary difference different difficult digital
            direct directory disable display distance distribute document dog domain done
            download draft drag draw dream drive drop dry duck duration dynamic each edit
            effect effort egg either elapse element else email enable encrypt end energy
            engine english enjoy enter entry environment error escape estimate event every
            evidence exact example exchange exclude execute exist exit expand expect expert
            export express extend extra fail failure fast feature feed feedback file filter
            final find fine finish fire firm first fix flag flash flat focus folder follow
            font food force form format forward found frame free fresh friend front fruit
            full function game gate gather general generate get gift git give global goal
            gold google gradle graphic great green group grow growth guess guest guide
            gun hack handle hang happen happy hard hardware hash head health heart heat
            height hello help hidden high history hit hold home hope host hot hour house
            http icon idea idle ignore image import improve include increase index info
            initial input insert inside install instance intent interface internet
            interval intro invalid invert invest invite ip item java job join js json jump
            key keyboard kill kind knowledge label language large last late launch layout
            lazy lead leader learn leave left length less level library license life lift
            light limit line link list live load local lock log login long look loop
            lower machine mail main make manage manual map margin mark market master
            material match max meaning media medium memory menu merge message method
            middle min minor minute mirror miss mix model modern modify monitor month
            more morning most mouse move movie much music must my name navy near need
            negative network new news next nice night node none normal note nothing notice
            notify now number object observe obtain office offline often oil old omit
            online only open operate operator option orange order org original output
            over package page paint panel paper parent parse path pattern pause payment
            people percent performance permission person phone photo pick picture piece
            pin pipe pixel place plan platform play player plugin plus point policy pool
            port position post power press price print prior private process produce
            product profile program project prompt property protect prove provide public
            publish pull pure push quick quit quote radio random range rate read ready
            real reason receive recent record recycle red reduce refresh region register
            regular release reload remote remove rename render repair repeat replace
            reply report request reset resolve resource response result resume retry
            return reveal reverse review reward right ring role room root rotate route
            row run save scale scan screen script scroll search secure security select
            self sell send sensor separate sequence server service session set settings
            setup share shift ship shortcut show sign signature simple single site size
            slash sleep slice slow small smart socket software solve sort source space
            speak speed spell sport spring square stack stage stand start state static
            status step stop storage store stream street strength string structure
            student style subject submit subscribe success such sudden sum super supply
            support surface switch symbol sync system table tag target task team tech
            template temporary term terminal test text theme thread time title toast
            tool top total touch track traffic train transfer translate trash travel
            tree trigger true trust try tuple turn tutorial type undo union unique unit
            unknown update upgrade upload upper use user utility valid value variable
            version video view virtual virus visit voice volume vote wait wake wallet
            want warn watch wave web week weight welcome well west what when where which
            while white widget wide width wifi window wire wireless word work world
            write xml year yellow yes yield zip zone
        
        """

        /** Common Hindi words in Devanagari, ordered roughly by frequency. */
        private const val HINDI_WORDS = """
            है हैं था थी थे थीं हूँ हो होगा होगी होंगे होती होते होना होने होकर हुआ हुई हुए
            क्या कैसे कहाँ कब क्यों कौन किस किसी कितना कितने कितनी
            यह वह ये वे यहाँ वहाँ इधर उधर अब तब पहले बाद फिर अभी हमेशा कभी
            नमस्ते धन्यवाद शुक्रिया ठीक अच्छा बुरा सही गलत बढ़िया बहुत थोड़ा थोड़ी
            मैं तुम आप हम मेरा मेरी मेरे तुम्हारा तुम्हारी तुम्हारे आपका आपकी आपके
            घर दफ्तर स्कूल कॉलेज दुकान बाज़ार सड़क रास्ता गाँव शहर देश दुनिया जगह समय
            दिन रात सुबह शाम दोपहर रविवार सोमवार मंगलवार बुधवार गुरुवार शुक्रवार शनिवार
            जनवरी फरवरी मार्च अप्रैल मई जून जुलाई अगस्त सितंबर अक्टूबर नवंबर दिसंबर
            खाना पानी चाय कॉफी दूध ब्रेड चावल दाल सब्ज़ी फल सेब केला संतरा पिज़्ज़ा बर्गर
            पैसा पैसे रुपया कीमत दाम बिल कार्ड बैंक वॉलेट भुगतान
            काम करना करता करती करते कर रहा कर रही करेंगे किया
            जाना आना देखना सुनना बोलना कहना लिखना पढ़ना समझना सोचना जानना भूलना याद
            देना लेना खरीदना बेचना खोलना बंद शुरू रोकना चलना दौड़ना कूदना गिरना
            बैठना उठना सोना जागना धोना साफ़ बनाना बनाया
            माँ पिता बाप माता भाई बहन बेटा बेटी पति पत्नी दादा दादी नाना नानी चाचा चाची मामा मामी
            दोस्त यार साथी लड़का लड़की बच्चा बच्ची बच्चे आदमी औरत स्त्री पुरुष लोग
            डॉक्टर नर्स अध्यापक शिक्षक छात्र छात्रा इंजीनियर वकील ड्राइवर पायलट रसोइया मैनेजर
            फ़ोन मोबाइल कंप्यूटर लैपटॉप कीबोर्ड स्क्रीन कैमरा प्रिंटर इंटरनेट
            फ़ाइल फ़ोल्डर दस्तावेज़ तस्वीर फ़ोटो वीडियो संगीत गाना ऐप सॉफ़्टवेयर हार्डवेयर
            कोड प्रोग्राम स्क्रिप्ट कमांड टर्मिनल शेल सर्वर डेटाबेस नेटवर्क पासवर्ड लॉगिन
            यूज़र अकाउंट प्रोफ़ाइल सेटिंग मेन्यू बटन लिंक पेज वेबसाइट लेख
            शब्द टेक्स्ट अक्षर अंक पंक्ति पैराग्राफ़ वाक्य भाषा अंग्रेज़ी हिंदी हंगेरियन
            बड़ा छोटा लंबा ऊँचा नीचा तेज़ धीमा गर्म ठंडा नया पुराना साफ़ गंदा सुंदर
            लाल नीला हरा पीला काला सफ़ेद सुनहरा चाँदी भूरा गुलाबी बैंगनी नारंगी
            एक दो तीन चार पाँच छह सात आठ नौ दस ग्यारह बारह बीस सौ हज़ार लाख करोड़
            चाहना चाहते चाहती पसंद मांगना विश्वास पता नाम ईमेल नंबर लोकेशन
            कृपया क्षमा माफ़ी
        """

        /** romanized Hinglish = Devanagari equivalent, one pair per line. */
        private const val HINGLISH_PAIRS = """
            namaste=नमस्ते
            dhanyavaad=धन्यवाद
            dhanyavad=धन्यवाद
            shukriya=शुक्रिया
            theek=ठीक
            thik=ठीक
            accha=अच्छा
            achha=अच्छा
            sahi=सही
            galat=गलत
            badiya=बढ़िया
            badhiya=बढ़िया
            bura=बुरा
            kaise=कैसे
            kya=क्या
            kahan=कहाँ
            kahaan=कहाँ
            kab=कब
            kyun=क्यों
            kyu=क्यों
            kaun=कौन
            kis=किस
            kitna=कितना
            kitne=कितने
            hain=हैं
            hai=है
            ho=हो
            hoga=होगा
            hogee=होगी
            tha=था
            thi=थी
            the=थे
            hoon=हूँ
            hoo=हूँ
            han=हाँ
            haan=हाँ
            nahi=नहीं
            nahin=नहीं
            na=ना
            ji=जी
            bhai=भाई
            bhaiya=भैया
            didi=दीदी
            mama=मामा
            papa=पापा
            mata=माता
            pita=पिता
            beta=बेटा
            beti=बेटी
            dost=दोस्त
            yaar=यार
            ladka=लड़का
            ladki=लड़की
            bacha=बच्चा
            baccha=बच्चा
            bacche=बच्चे
            aurat=औरत
            admi=आदमी
            aadmi=आदमी
            log=लोग
            ghar=घर
            dafatar=दफ्तर
            school=स्कूल
            college=कॉलेज
            dukan=दुकान
            bazaar=बाज़ार
            road=रोड
            rasta=रास्ता
            gaon=गाँव
            shahar=शहर
            desh=देश
            duniya=दुनिया
            jagah=जगह
            waqt=वक़्त
            samay=समय
            din=दिन
            raat=रात
            subah=सुबह
            shaam=शाम
            dopahar=दोपहर
            aaj=आज
            kal=कल
            parso=परसो
            hamesha=हमेशा
            kabhi=कभी
            abhi=अभी
            ab=अब
            phir=फिर
            fir=फिर
            pehle=पहले
            baad=बाद
            khana=खाना
            pani=पानी
            paani=पानी
            chai=चाय
            coffee=कॉफ़ी
            doodh=दूध
            bread=ब्रेड
            chawal=चावल
            dal=दाल
            sabzi=सब्ज़ी
            fal=फल
            seb=सेब
            kela=केला
            santra=संतरा
            pizza=पिज़्ज़ा
            burger=बर्गर
            paisa=पैसा
            paise=पैसे
            rupaya=रुपया
            rupiya=रुपिया
            keemat=कीमत
            daam=दाम
            bill=बिल
            card=कार्ड
            bank=बैंक
            wallet=वॉलेट
            payment=भुगतान
            kaam=काम
            kam=काम
            karna=करना
            kar=कर
            karte=करते
            karti=करती
            karne=करने
            karunga=करूँगा
            kiya=किया
            jana=जाना
            ja=जा
            jaate=जाते
            jaati=जाती
            aana=आना
            aa=आ
            aate=आते
            aati=आती
            aaya=आया
            aayi=आई
            dekhna=देखना
            dekh=देख
            dekha=देखा
            sun=सुन
            suna=सुना
            bolna=बोलना
            bol=बोल
            bole=बोले
            kaha=कहा
            likhna=लिखना
            likh=लिख
            likha=लिखा
            padhna=पढ़ना
            padh=पढ़
            padha=पढ़ा
            samajh=समझ
            samajhna=समझना
            samjha=समझा
            janna=जानना
            jaan=जान
            bhool=भूल
            bhoolna=भूलना
            yaad=याद
            chahna=चाहना
            chahte=चाहते
            chahti=चाहती
            pasand=पसंद
            maangna=मांगना
            dena=देना
            de=दे
            diya=दिया
            lena=लेना
            le=ले
            liya=लिया
            khareedna=खरीदना
            khareed=खरीद
            bechna=बेचना
            bech=बेच
            kholna=खोलना
            kholo=खोलो
            band=बंद
            shuru=शुरू
            rokna=रोकना
            chalna=चलना
            chal=चल
            chala=चला
            daudna=दौड़ना
            koodna=कूदना
            girna=गिरना
            gira=गिरा
            uthna=उठना
            uth=उठ
            baithna=बैठना
            baith=बैठ
            sona=सोना
            so=सो
            jagna=जागना
            jag=जाग
            dhona=धोना
            saaf=साफ़
            bana=बना
            chota=छोटा
            chhota=छोटा
            bada=बड़ा
            lamba=लंबा
            uchha=ऊँचा
            neeche=नीचे
            upar=ऊपर
            tej=तेज़
            dhire=धीरे
            garam=गर्म
            thanda=ठंडा
            naya=नया
            purana=पुराना
            sundar=सुंदर
            safed=सफ़ेद
            kala=काला
            lal=लाल
            neela=नीला
            hara=हरा
            peela=पीला
            gulabi=गुलाबी
            baingani=बैंगनी
            narangi=नारंगी
            chandi=चाँदी
            ek=एक
            do=दो
            teen=तीन
            char=चार
            paanch=पाँच
            chhah=छह
            saat=सात
            aath=आठ
            nau=नौ
            das=दस
            gyarah=ग्यारह
            baarah=बारह
            bees=बीस
            sau=सौ
            hazaar=हज़ार
            lakh=लाख
            crore=करोड़
            phone=फ़ोन
            mobile=मोबाइल
            computer=कंप्यूटर
            keyboard=कीबोर्ड
            screen=स्क्रीन
            camera=कैमरा
            printer=प्रिंटर
            internet=इंटरनेट
            wifi=वाई-फ़ाई
            file=फ़ाइल
            folder=फ़ोल्डर
            photo=फ़ोटो
            video=वीडियो
            music=संगीत
            gaana=गाना
            app=ऐप
            software=सॉफ़्टवेयर
            code=कोड
            program=प्रोग्राम
            command=कमांड
            terminal=टर्मिनल
            shell=शेल
            server=सर्वर
            database=डेटाबेस
            network=नेटवर्क
            password=पासवर्ड
            login=लॉगिन
            user=यूज़र
            account=अकाउंट
            profile=प्रोफ़ाइल
            settings=सेटिंग
            menu=मेन्यू
            button=बटन
            link=लिंक
            page=पेज
            website=वेबसाइट
            language=भाषा
            angrezi=अंग्रेज़ी
            hindi=हिंदी
            hinglish=हिंग्लिश
        """
    }

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Words typed by the user; value = how many times they were completed. */
    private val learned = mutableMapOf<String, Int>()

    private fun parseWords(source: String, minLength: Int = 2): List<String> = source.trim()
        .split(Regex("\\s+"))
        .filter { it.length >= minLength }
        .map { it.lowercase(Locale.ROOT) }
        .distinct()

    /** Ordered roughly by frequency: earlier words rank higher. */
    private val commonWords: List<String> = parseWords(COMMON_WORDS)
    private val hindiWords: List<String> = parseWords(HINDI_WORDS)
    private val rankByWord: Map<String, Int> =
        commonWords.withIndex().associate { (index, word) -> word to (commonWords.size - index) }
    private val hindiRank: Map<String, Int> =
        hindiWords.withIndex().associate { (index, word) -> word to (hindiWords.size - index) }

    /** Romanized Hinglish → Devanagari, in frequency order. */
    private val hinglish: List<Pair<String, String>> = HINGLISH_PAIRS.trim().lines().mapNotNull { line ->
        val parts = line.split("=")
        if (parts.size == 2) parts[0].trim().lowercase(Locale.ROOT) to parts[1].trim() else null
    }
    private val hinglishRank: Map<String, Int> =
        hinglish.withIndex().associate { (index, pair) -> pair.first to (hinglish.size - index) }
    private val hinglishToHindi: Map<String, String> = hinglish.toMap()

    // --- on-device AI additions (phase 0-2) -----------------------------------
    private val predictor = NextWordPredictor(context)
    private val aiPrefs = context.getSharedPreferences(AiSettings.PREFS, Context.MODE_PRIVATE)
    private val knownWords: Set<String> =
        (commonWords + hindiWords + hinglish.map { it.first }).toSet()
    private val wordFrequency: Map<String, Int> =
        commonWords.withIndex().associate { (index, word) -> word to (commonWords.size - index) }
    private val correctionEngine = CorrectionEngine(knownWords, wordFrequency) { learned.keys }

    var nextWordEnabled: Boolean
        get() = predictor.enabled
        set(value) { predictor.enabled = value }

    var autocorrectEnabled: Boolean
        get() = aiPrefs.getBoolean(AiSettings.KEY_AUTOCORRECT, AiSettings.DEFAULT_AUTOCORRECT)
        set(value) = aiPrefs.edit().putBoolean(AiSettings.KEY_AUTOCORRECT, value).apply()

    var enabled: Boolean = prefs.getBoolean(KEY_ENABLED, true)
        private set

    init {
        prefs.all.forEach { (key, value) ->
            if (key != KEY_ENABLED && value is Int && value > 0) {
                learned[key.lowercase(Locale.ROOT)] = value
            }
        }
    }

    fun setEnabled(value: Boolean) {
        enabled = value
        prefs.edit().putBoolean(KEY_ENABLED, value).apply()
    }

    /** Warm the model in the background so the first suggestion is not delayed. */
    fun warmUp() = predictor.ensureLoaded()

    /**
     * Snapshot of the text before the cursor. Must be taken on the main thread
     * (InputConnection is a binder to the client app), then handed to the
     * background suggestion worker so no extra binder call is needed there.
     */
    fun snapshot(inputConnection: android.view.inputmethod.InputConnection?): String =
        inputConnection?.getTextBeforeCursor(MAX_LOOKBACK, 0)?.toString().orEmpty()

    /** Last one or two complete words before the cursor (for next-word context). */
    fun recentWords(inputConnection: android.view.inputmethod.InputConnection?): List<String> =
        recentWords(snapshot(inputConnection))

    /** Pure function variant used by the background worker. */
    fun recentWords(textBeforeCursor: String): List<String> =
        predictor.recentWords(textBeforeCursor)

    /**
     * A letter, or a combining mark (Devanagari matras and viramas are marks,
     * not letters — without this, "नमस्ते" would be cut at "नमस्").
     */
    private fun isWordChar(c: Char): Boolean {
        if (c.isLetter()) return true
        val type = Character.getType(c)
        return type == Character.NON_SPACING_MARK.toInt() ||
            type == Character.COMBINING_SPACING_MARK.toInt() ||
            type == Character.ENCLOSING_MARK.toInt()
    }

    private fun hasDevanagari(text: String): Boolean =
        text.any { it.code in 0x0900..0x097F }

    /**
     * Returns the unfinished word at the end of [textBeforeCursor], lowercased.
     * Works for Latin, Devanagari (including matras) and romanized Hinglish.
     */
    fun currentWord(textBeforeCursor: String): String {
        var start = textBeforeCursor.length
        while (start > 0 && isWordChar(textBeforeCursor[start - 1])) start--
        return textBeforeCursor.substring(start).lowercase(Locale.ROOT)
    }

    /** Convenience wrapper used by the IME. */
    fun currentWord(inputConnection: android.view.inputmethod.InputConnection?): String {
        val before = inputConnection?.getTextBeforeCursor(MAX_LOOKBACK, 0)?.toString().orEmpty()
        return currentWord(before)
    }

    /** Remembers a completed word, in any script, and its local next-word context. */
    fun learn(rawWord: String, contextWords: List<String> = emptyList()) {
        val word = rawWord.lowercase(Locale.ROOT).trim()
        if (word.length < 2 || !word.all(::isWordChar)) return
        val next = (learned[word] ?: 0) + 1
        learned[word] = next
        prefs.edit().putInt(word, next).apply()
        if (contextWords.isNotEmpty()) predictor.learn(contextWords, word)
    }

    /**
     * Up to [limit] suggestions for [prefix], best first.
     *
     * - Devanagari prefix → Hindi dictionary only.
     * - Latin prefix → English + romanized Hinglish; when the typed romanization is
     *   complete (or at least 4 letters), its Devanagari form is offered too, so
     *   typing "namaste" can insert "नमस्ते" directly.
     * - Personal words always outrank the built-in lists.
     */
    fun suggestions(
        prefix: String,
        limit: Int = 3,
        contextWords: List<String> = emptyList()
    ): List<String> {
        val needle = prefix.lowercase(Locale.ROOT)

        // No partial word: show only next-word predictions after a separator.
        if (needle.isEmpty()) {
            return predictor.predict(contextWords, "", limit).keys.take(limit)
        }
        if (!needle.all(::isWordChar)) return emptyList()

        val scored = ArrayList<Pair<String, Int>>(48)

        if (hasDevanagari(needle)) {
            hindiRank.forEach { (word, rank) ->
                if (word.startsWith(needle)) {
                    scored.add(word to score(rank, word, needle, exact = word == needle))
                }
            }
        } else {
            rankByWord.forEach { (word, rank) ->
                if (word.startsWith(needle)) {
                    scored.add(word to score(rank, word, needle, exact = word == needle))
                }
            }
            hinglishRank.forEach { (roman, rank) ->
                if (!roman.startsWith(needle)) return@forEach
                scored.add(roman to score(rank, roman, needle, exact = roman == needle) - 200)
                // Offer the Hindi word itself once the romanization is recognizable.
                if (needle.length >= 4 || roman == needle) {
                    hinglishToHindi[roman]?.let { hindi ->
                        scored.add(hindi to (9_000 + rank - minOf(hindi.length, 12)))
                    }
                }
            }
        }

        learned.forEach { (word, count) ->
            if (word.startsWith(needle) && !rankByWord.containsKey(word) &&
                !hindiRank.containsKey(word) && !hinglishRank.containsKey(word)
            ) {
                // Personal words outrank the built-in lists.
                scored.add(word to (10_000 + minOf(count, 100) * 10 - word.length))
            }
        }

        // Autocorrect is a tappable replacement, never a silent rewrite.
        if (autocorrectEnabled) {
            correctionEngine.suggest(needle)?.let { fixed -> scored.add(fixed to 8_000) }
        }

        // Next-word model: bounded bonus so predictions promote a word without
        // overriding exact matches, completions or personal learned words.
        predictor.predict(contextWords, needle, limit + 4).forEach { (word, value) ->
            scored.add(word to (2_000 + value))
        }

        // One word can be reached by several aliases ("thik" and "theek" → ठीक).
        val best = LinkedHashMap<String, Int>()
        scored.forEach { (word, value) ->
            if ((best[word] ?: Int.MIN_VALUE) < value) best[word] = value
        }

        return best.entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }
                .thenBy { it.key.length })
            .take(limit)
            .map { it.key }
    }

    private fun score(rank: Int, word: String, prefix: String, exact: Boolean): Int {
        var value = rank
        if (exact) value += 20_000
        // Prefer the closer completion when two words are otherwise comparable.
        value -= minOf(word.length - prefix.length, 12)
        return value
    }
}
