package com.amiitdev.termuxkeyboard

import android.content.Context
import java.util.Locale

/**
 * Tiny on-device word suggestion engine.
 *
 * It does two things only:
 *  1. Prefix lookup over a small, ordered list of common English words.
 *  2. Learns words the user actually types (stored in SharedPreferences) so the
 *     strip becomes personal over time.
 *
 * No network access, no new dependencies, no changes to how keys commit text.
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
    }

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Words typed by the user; value = how many times they were completed. */
    private val learned = mutableMapOf<String, Int>()

    /** Ordered roughly by frequency: earlier words rank higher. */
    private val commonWords: List<String> = COMMON_WORDS
        .trim()
        .split(Regex("\\s+"))
        .filter { it.length >= 2 }
        .map { it.lowercase(Locale.ROOT) }
        .distinct()

    private val rankByWord: Map<String, Int> =
        commonWords.withIndex().associate { (index, word) -> word to (commonWords.size - index) }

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

    /**
     * Returns the unfinished word at the end of [textBeforeCursor], lowercased.
     * Only letters count, so punctuation terminates a word.
     */
    fun currentWord(textBeforeCursor: String): String {
        var start = textBeforeCursor.length
        while (start > 0 && textBeforeCursor[start - 1].isLetter()) start--
        return textBeforeCursor.substring(start).lowercase(Locale.ROOT)
    }

    /** Convenience wrapper used by the IME. */
    fun currentWord(inputConnection: android.view.inputmethod.InputConnection?): String {
        val before = inputConnection?.getTextBeforeCursor(MAX_LOOKBACK, 0)?.toString().orEmpty()
        return currentWord(before)
    }

    /** Remembers a completed word. Ignore very short / non-letter tokens. */
    fun learn(rawWord: String) {
        val word = rawWord.lowercase(Locale.ROOT).trim()
        if (word.length < 2 || !word.all { it.isLetter() }) return
        val next = (learned[word] ?: 0) + 1
        learned[word] = next
        prefs.edit().putInt(word, next).apply()
    }

    /**
     * Up to [limit] suggestions for [prefix], best first.
     * The exact word is included when it is known, so tapping it just finishes the word.
     */
    fun suggestions(prefix: String, limit: Int = 3): List<String> {
        val needle = prefix.lowercase(Locale.ROOT)
        if (needle.isEmpty() || !needle.all { it.isLetter() }) return emptyList()

        val scored = ArrayList<Pair<String, Int>>(24)

        rankByWord.forEach { (word, rank) ->
            if (word.startsWith(needle)) {
                scored.add(word to score(rank, word, needle, exact = word == needle))
            }
        }
        learned.forEach { (word, count) ->
            if (word.startsWith(needle) && !rankByWord.containsKey(word)) {
                // Personal words outrank the built-in list.
                scored.add(word to (10_000 + minOf(count, 100) * 10 - word.length))
            }
        }

        return scored
            .sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first.length })
            .take(limit)
            .map { it.first }
    }

    private fun score(rank: Int, word: String, prefix: String, exact: Boolean): Int {
        var value = rank
        if (exact) value += 20_000
        // Prefer the closer completion when two words are otherwise comparable.
        value -= minOf(word.length - prefix.length, 12)
        return value
    }

}
