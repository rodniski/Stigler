package app.stigler.core.recipe

import app.stigler.core.model.FoodGroup
import app.stigler.core.model.FoodGroup.AVES
import app.stigler.core.model.FoodGroup.CARNE_BOVINA
import app.stigler.core.model.FoodGroup.CARNE_SUINA
import app.stigler.core.model.FoodGroup.CEREAIS
import app.stigler.core.model.FoodGroup.FRUTAS
import app.stigler.core.model.FoodGroup.LATICINIOS
import app.stigler.core.model.FoodGroup.LEGUMINOSAS
import app.stigler.core.model.FoodGroup.MIUDOS
import app.stigler.core.model.FoodGroup.OLEAGINOSAS
import app.stigler.core.model.FoodGroup.OLEOS
import app.stigler.core.model.FoodGroup.OVOS
import app.stigler.core.model.FoodGroup.PEIXES
import app.stigler.core.model.FoodGroup.TUBERCULOS
import app.stigler.core.model.FoodGroup.VERDURAS
import app.stigler.core.recipe.Gender.F
import app.stigler.core.recipe.Gender.M

/**
 * Tabela de preparo: como cada alimento é feito, quanto tempo leva e como aparece no nome do
 * prato. A chave é o grupo do alimento mais palavras do nome (sem acento); a primeira regra que
 * serve vale, por isso as mais específicas vêm antes ("batata doce" antes de "batata").
 *
 * Cobre toda a base embarcada (há teste que garante). Alimento importado cai na mesma regra se
 * o nome bater; se não bater, [find] devolve `null` e a receita só manda servir.
 *
 * Tempos e modos são conhecimento geral de cozinha, aproximados. Nada aqui é dado nutricional.
 */
internal object PrepTable {
    private class Rule(val groups: Set<FoodGroup>, keys: List<String>, val prep: Prep) {
        /** Cada chave é uma lista de alternativas separadas por "|"; todas as chaves têm de bater. */
        private val keys: List<List<String>> = keys.map { key -> key.split('|').map { " $it " } }

        fun matches(group: FoodGroup?, name: String): Boolean =
            (group == null || group in groups) && keys.all { alternatives -> alternatives.any { it in name } }
    }

    /** Preparo do alimento, ou `null` se a tabela não o conhece. */
    fun find(item: RecipeItem): Prep? {
        val name = PtBr.normalize(item.name)
        return rules.firstOrNull { it.matches(item.group, name) }?.prep
    }

    private val rules = ArrayList<Rule>()

    private fun rule(groups: Set<FoodGroup>, keys: String, prep: Prep) {
        rules += Rule(groups, keys.split(' ').filter { it.isNotEmpty() }.map { it.replace('_', ' ') }, prep)
    }

    private fun rule(group: FoodGroup, keys: String, prep: Prep) = rule(setOf(group), keys, prep)

    // ------------------------------------------------------------------ preparos comuns

    private const val PAN = "em frigideira antiaderente"

    private fun grill(minutesEachSide: Int, cut: String = "") =
        Cook("Grelhe {x}$cut {g} por cerca de $minutesEachSide min de cada lado", minutesEachSide * 2, noFat = PAN)

    private fun roast(minutes: Int, heat: Int = 200) = Cook("Asse {x} no forno a $heat °C por cerca de $minutes min", minutes)

    private fun pressure(minutes: Int) = Cook("Cozinhe {x} na pressão por cerca de $minutes min", minutes, dry = false)

    private fun boil(minutes: Int, how: String = "em água") = Cook("Cozinhe {x} $how por cerca de $minutes min", minutes, dry = false)

    private fun saute(minutes: Int) = Cook("Refogue {x} {g} por cerca de $minutes min", minutes, noFat = "com um pouco de água")

    private fun meat(name: String, gender: Gender, title: String, cook: Cook, short: String = name, board: String = short, flags: Set<Flag> = emptySet()) =
        Prep(Kind.MEAT, Noun(name, gender, short = short), title = title, board = board, cook = cook, raw = Raw.COOKED, flags = flags)

    private fun veg(name: String, gender: Gender, boil: Cook, sauteMinutes: Int?) = Prep(
        Kind.VEG_COOKED,
        Noun(name, gender),
        cook = boil,
        saute = sauteMinutes?.let(::saute),
        sauteTitle = sauteMinutes?.let { "$name ${if (gender == F) "refogada" else "refogado"}" },
        raw = Raw.COOKED,
    )

    private fun salad(name: String, gender: Gender, vararg flags: Flag, short: String = name) =
        Prep(Kind.VEG_RAW, Noun(name, gender, short = short), raw = Raw.BOUGHT, flags = flags.toSet())

    private fun fruit(name: String, gender: Gender, ready: String, blends: Boolean = false, plural: Boolean = false) =
        Prep(Kind.FRUIT, Noun(name, gender, plural), raw = Raw.BOUGHT, fruit = ready, flags = if (blends) setOf(Flag.BLENDS) else emptySet())

    private const val PEEL = "Descasque {x}"
    private const val WASH = "Lave {x}"
    private const val CHOP = "Corte {x} em pedaços"

    private fun plain(kind: Kind, name: String, gender: Gender, short: String = name, raw: Raw = Raw.NONE, vararg flags: Flag) =
        Prep(kind, Noun(name, gender, short = short), raw = raw, flags = flags.toSet())

    init {
        // ---------------------------------------------------------------- cereais, pães e massas
        val rice = Cook("Cozinhe {x} em água por cerca de 15 min", 15, dry = false)
        rule(CEREAIS, "arroz integral", Prep(Kind.GRAIN, Noun("arroz integral", M, short = "arroz"), cook = boil(30), raw = Raw.COOKED))
        rule(CEREAIS, "arroz", Prep(Kind.GRAIN, Noun("arroz", M), cook = rice, raw = Raw.COOKED))
        val pasta = Cook("Cozinhe {x} em água fervente por cerca de 10 min e escorra", 10, dry = false)
        rule(CEREAIS, "macarrao|massa|espaguete integral", Prep(Kind.GRAIN, Noun("macarrão integral", M, short = "macarrão"), cook = pasta, raw = Raw.COOKED, flags = setOf(Flag.PASTA)))
        rule(CEREAIS, "macarrao|massa|espaguete", Prep(Kind.GRAIN, Noun("macarrão", M), cook = pasta, raw = Raw.COOKED, flags = setOf(Flag.PASTA)))
        rule(CEREAIS, "aveia", plain(Kind.OATS, "aveia", F))
        rule(
            CEREAIS,
            "pao_de_queijo",
            Prep(Kind.BREAD, Noun("pão de queijo", M), cook = Cook("Asse {x} no forno a 180 °C por cerca de 25 min", 25), raw = Raw.BOUGHT),
        )
        rule(CEREAIS, "pao frances", plain(Kind.BREAD, "pão francês", M, "pão", Raw.NONE, Flag.SANDWICH))
        rule(CEREAIS, "pao integral", plain(Kind.BREAD, "pão de forma integral", M, "pão", Raw.NONE, Flag.SANDWICH))
        rule(CEREAIS, "pao forma", plain(Kind.BREAD, "pão de forma", M, "pão", Raw.NONE, Flag.SANDWICH))
        rule(CEREAIS, "pao", plain(Kind.BREAD, "pão", M, "pão", Raw.NONE, Flag.SANDWICH))
        rule(
            CEREAIS,
            "angu|polenta",
            Prep(
                Kind.GRAIN,
                Noun("angu", M),
                cook = Cook("Prepare {x} cozinhando o fubá em água por cerca de 20 min, sem parar de mexer", 20, dry = false),
                raw = Raw.COOKED,
                rawOf = "de fubá",
            ),
        )
        rule(
            CEREAIS,
            "cuscuz",
            Prep(
                Kind.GRAIN,
                Noun("cuscuz", M),
                cook = Cook("Umedeça o flocão com água e uma pitada de sal, espere cerca de 10 min e cozinhe {x} no vapor por cerca de 10 min", 20, dry = false),
                raw = Raw.COOKED,
                rawOf = "de flocão de milho",
                flags = setOf(Flag.SNACK_BASE),
            ),
        )
        rule(CEREAIS, "milho conserva|lata", Prep(Kind.VEG_RAW, Noun("milho em conserva", M, short = "milho"), raw = Raw.BOUGHT))
        rule(
            CEREAIS,
            "milho",
            Prep(Kind.GRAIN, Noun("milho-verde", M, short = "milho"), cook = boil(10), raw = Raw.BOUGHT, flags = setOf(Flag.SNACK_BASE)),
        )
        rule(
            CEREAIS,
            "pipoca",
            Prep(
                Kind.POPCORN,
                Noun("pipoca", F),
                cook = Cook("Estoure {x} em panela tampada, em fogo médio, por cerca de 5 min", 5),
                raw = Raw.COOKED,
                rawOf = "de milho de pipoca",
            ),
        )
        rule(
            CEREAIS,
            "tapioca",
            Prep(Kind.BREAD, Noun("tapioca", F), cook = Cook("Faça {x} na frigideira quente, por cerca de 2 min de cada lado", 5), flags = setOf(Flag.SANDWICH)),
        )

        // ---------------------------------------------------------------------- batatas e raízes
        fun tuber(name: String, gender: Gender, title: String, cook: Cook, vararg flags: Flag) =
            Prep(Kind.TUBER, Noun(name, gender), title = title, cook = cook, raw = Raw.COOKED, flags = flags.toSet())
        rule(TUBERCULOS, "batata doce", tuber("batata-doce", F, "batata-doce", boil(25), Flag.SNACK_BASE))
        rule(TUBERCULOS, "batata assada", tuber("batata", F, "batata assada", Cook("Asse {x} com casca no forno a 200 °C por cerca de 45 min", 45)))
        rule(TUBERCULOS, "mandioquinha|baroa", tuber("mandioquinha", F, "mandioquinha", boil(20)))
        rule(TUBERCULOS, "batata", tuber("batata", F, "batata", boil(20)))
        rule(TUBERCULOS, "inhame", tuber("inhame", M, "inhame", boil(25)))
        rule(TUBERCULOS, "cara", tuber("cará", M, "cará", boil(25)))
        rule(TUBERCULOS, "farinha mandioca", plain(Kind.FLOUR, "farinha de mandioca", F, "farinha"))
        rule(TUBERCULOS, "mandioca|aipim|macaxeira", tuber("mandioca", F, "mandioca", boil(30), Flag.SNACK_BASE))

        // ------------------------------------------------------------------------ feijões e grãos
        fun legume(name: String, gender: Gender, short: String, cook: Cook) =
            Prep(Kind.LEGUME, Noun(name, gender, short = short), cook = cook, raw = Raw.COOKED)
        rule(
            LEGUMINOSAS,
            "tofu",
            Prep(Kind.TOFU, Noun("tofu", M), title = "tofu grelhado", cook = grill(3, " em fatias")),
        )
        rule(LEGUMINOSAS, "feijao preto", legume("feijão-preto", M, "feijão", pressure(30)))
        rule(LEGUMINOSAS, "feijao fradinho", legume("feijão-fradinho", M, "feijão", pressure(15)))
        rule(LEGUMINOSAS, "feijao", Prep(Kind.LEGUME, Noun("feijão-carioca", M, short = "feijão"), title = "feijão", cook = pressure(30), raw = Raw.COOKED))
        rule(LEGUMINOSAS, "lentilha", legume("lentilha", F, "lentilha", boil(25)))
        rule(LEGUMINOSAS, "grao bico", legume("grão-de-bico", M, "grão-de-bico", pressure(40)))

        // -------------------------------------------------------------------------- frango e aves
        rule(
            AVES,
            "linguica",
            meat("linguiça de frango", F, "linguiça de frango grelhada", Cook("Grelhe {x} {g} por cerca de 12 min, virando", 12, noFat = PAN), short = "linguiça"),
        )
        rule(AVES, "peito frango", meat("peito de frango", M, "frango grelhado", grill(5), short = "frango"))
        val thigh = Cook("Asse {x} no forno a 200 °C por cerca de 40 min, ou grelhe em fogo médio por cerca de 10 min de cada lado", 40)
        rule(AVES, "sobrecoxa", meat("sobrecoxa de frango", F, "sobrecoxa assada", thigh, short = "sobrecoxa"))
        rule(AVES, "coxa", meat("coxa de frango", F, "coxa de frango assada", thigh, short = "coxa de frango"))
        rule(AVES, "peru", meat("peru", M, "peru assado", roast(40, 180)))
        rule(AVES, "frango", meat("frango", M, "frango grelhado", grill(5)))

        // -------------------------------------------------------------------------------- miúdos
        rule(
            MIUDOS,
            "moela",
            meat("moela", F, "moela", Cook("Cozinhe {x} na pressão por cerca de 25 min e doure {g} por cerca de 3 min", 30, noFat = PAN)),
        )
        val liver = setOf(Flag.LIVER)
        rule(
            MIUDOS,
            "figado frango",
            meat("fígado de frango", M, "fígado de frango grelhado", Cook("Grelhe {x} {g} por cerca de 3 min de cada lado, sem deixar passar do ponto", 6, noFat = PAN), flags = liver),
        )
        rule(
            MIUDOS,
            "coracao frango",
            meat(
                "coração de frango",
                M,
                "coração de frango grelhado",
                Cook("Espete {x} em palitos e grelhe {g} em fogo alto por cerca de 8 min, virando", 8, noFat = PAN),
            ),
        )
        rule(
            MIUDOS,
            "figado",
            meat("fígado bovino", M, "bife de fígado", Cook("Grelhe {x} em bifes finos {g} por cerca de 2 min de cada lado", 4, noFat = PAN), short = "fígado", flags = liver),
        )
        rule(
            MIUDOS,
            "coracao",
            meat(
                "coração bovino",
                M,
                "coração grelhado",
                Cook("Corte {x} em cubos e grelhe {g} em fogo alto por cerca de 3 min de cada lado", 6, noFat = PAN),
                short = "coração",
            ),
        )
        rule(MIUDOS, "bucho|dobradinha", meat("bucho", M, "dobradinha", pressure(40)))

        // -------------------------------------------------------------------------- carne bovina
        rule(CARNE_BOVINA, "musculo", meat("músculo", M, "músculo cozido", pressure(40)))
        rule(CARNE_BOVINA, "patinho", meat("patinho", M, "patinho assado", roast(40, 180)))
        rule(CARNE_BOVINA, "acem", meat("acém", M, "acém de panela", pressure(40)))
        rule(CARNE_BOVINA, "coxao mole", meat("coxão mole", M, "bife de coxão mole", grill(3, " em bifes")))
        rule(CARNE_BOVINA, "lagarto", meat("lagarto", M, "lagarto assado", roast(50, 180)))
        rule(CARNE_BOVINA, "coxao duro", meat("coxão duro", M, "coxão duro de panela", pressure(45)))
        rule(
            CARNE_BOVINA,
            "carne moida",
            meat("carne moída", F, "carne moída refogada", Cook("Refogue {x} {g} por cerca de 8 min, mexendo para soltar", 8, noFat = "em panela antiaderente", dry = false)),
        )
        rule(CARNE_BOVINA, "contrafile|contra_file", meat("contrafilé", M, "contrafilé grelhado", grill(3)))
        rule(CARNE_BOVINA, "alcatra", meat("alcatra", F, "alcatra grelhada", grill(3)))
        rule(CARNE_BOVINA, "maminha", meat("maminha", F, "maminha grelhada", grill(4)))
        rule(CARNE_BOVINA, "paleta", meat("paleta bovina", F, "paleta de panela", pressure(45), short = "paleta"))
        rule(
            CARNE_BOVINA,
            "carne seca",
            meat("carne-seca", F, "carne-seca desfiada", Cook("Dessalgue {x} trocando a água, cozinhe na pressão por cerca de 30 min e desfie", 30, dry = false)),
        )

        // ------------------------------------------------------------------------ carne de porco
        rule(CARNE_SUINA, "pernil", meat("pernil", M, "pernil assado", roast(60, 180)))
        rule(CARNE_SUINA, "lombo", meat("lombo suíno", M, "lombo assado", roast(45, 180), short = "lombo"))
        rule(CARNE_SUINA, "bisteca", meat("bisteca suína", F, "bisteca", Cook("Frite {x} {g} por cerca de 5 min de cada lado", 10, noFat = PAN), short = "bisteca"))
        rule(CARNE_SUINA, "paleta", meat("paleta suína", F, "paleta suína cozida", pressure(40), short = "paleta"))
        rule(CARNE_SUINA, "linguica", meat("linguiça", F, "linguiça grelhada", Cook("Grelhe {x} {g} por cerca de 12 min, virando", 12, noFat = PAN)))
        rule(CARNE_SUINA, "presunto", Prep(Kind.COLD_CUT, Noun("presunto", M)))

        // ---------------------------------------------------------------------------------- ovos
        rule(OVOS, "ovo|ovos frito|fritos", Prep(Kind.EGG, Noun("ovos", M, plural = true), raw = Raw.BOUGHT, flags = setOf(Flag.EGG_FRIED)))
        rule(OVOS, "ovo|ovos cozido|cozidos", Prep(Kind.EGG, Noun("ovos", M, plural = true), raw = Raw.BOUGHT, flags = setOf(Flag.EGG_BOILED)))
        rule(OVOS, "ovo|ovos|omelete|omeletes", Prep(Kind.EGG, Noun("ovos", M, plural = true), raw = Raw.BOUGHT))

        // ---------------------------------------------------------------- peixes e frutos do mar
        val drained = Cook("Escorra {x}", 0, dry = false)
        rule(PEIXES, "sardinha lata|conserva", Prep(Kind.CANNED, Noun("sardinha em lata", F, short = "sardinha"), title = "sardinha", cook = drained, raw = Raw.BOUGHT))
        rule(PEIXES, "atum", Prep(Kind.CANNED, Noun("atum em lata", M, short = "atum"), title = "atum", cook = drained, raw = Raw.BOUGHT))
        rule(PEIXES, "sardinha", meat("sardinha", F, "sardinha assada", roast(20)))
        rule(PEIXES, "tilapia", meat("filé de tilápia", M, "tilápia grelhada", grill(4), short = "tilápia", board = "tilápia"))
        rule(PEIXES, "merluza", meat("filé de merluza", M, "merluza assada", roast(15), short = "merluza", board = "merluza"))
        rule(PEIXES, "corvina", meat("corvina", F, "corvina assada", roast(25)))
        rule(PEIXES, "salmao", meat("salmão", M, "salmão grelhado", grill(4)))
        rule(PEIXES, "abadejo", meat("filé de abadejo", M, "abadejo grelhado", grill(4), short = "abadejo", board = "abadejo"))

        // ---------------------------------------------------------------------- leite e derivados
        rule(LATICINIOS, "leite po", plain(Kind.MILK_POWDER, "leite em pó", M))
        rule(LATICINIOS, "leite semidesnatado", plain(Kind.MILK, "leite semidesnatado", M, "leite"))
        rule(LATICINIOS, "leite desnatado", plain(Kind.MILK, "leite desnatado", M, "leite"))
        rule(LATICINIOS, "leite integral", plain(Kind.MILK, "leite integral", M, "leite"))
        rule(LATICINIOS, "leite", plain(Kind.MILK, "leite", M))
        rule(LATICINIOS, "iogurte desnatado", plain(Kind.YOGURT, "iogurte desnatado", M, "iogurte"))
        rule(LATICINIOS, "iogurte", plain(Kind.YOGURT, "iogurte natural", M, "iogurte"))
        rule(LATICINIOS, "parmesao", plain(Kind.CHEESE, "parmesão ralado", M, "parmesão", Raw.NONE, Flag.GRATED))
        rule(LATICINIOS, "requeijao", plain(Kind.CHEESE, "requeijão", M, "requeijão", Raw.NONE, Flag.CREAMY))
        rule(LATICINIOS, "ricota", plain(Kind.CHEESE, "ricota", F))
        rule(LATICINIOS, "minas", plain(Kind.CHEESE, "queijo minas", M, "queijo"))
        rule(LATICINIOS, "mucarela|mussarela", plain(Kind.CHEESE, "muçarela", F))
        rule(LATICINIOS, "queijo prato", plain(Kind.CHEESE, "queijo prato", M, "queijo"))
        rule(LATICINIOS, "queijo", plain(Kind.CHEESE, "queijo", M))

        // --------------------------------------------------------------------- verduras e legumes
        val steam = "no vapor"
        rule(VERDURAS, "molho tomate", plain(Kind.SAUCE, "molho de tomate", M, "molho"))
        rule(VERDURAS, "couve flor", veg("couve-flor", F, boil(8, steam), 5))
        rule(
            VERDURAS,
            "couve refogada",
            Prep(Kind.VEG_COOKED, Noun("couve", F), title = "couve refogada", cook = saute(3), raw = Raw.COOKED),
        )
        rule(VERDURAS, "couve", veg("couve", F, boil(5, steam), 3))
        rule(VERDURAS, "repolho cru", salad("repolho cru", M, short = "repolho"))
        rule(VERDURAS, "repolho", veg("repolho", M, boil(5), 5))
        rule(VERDURAS, "alface", salad("alface", F))
        rule(VERDURAS, "tomate", salad("tomate", M, Flag.TOMATO))
        rule(VERDURAS, "cenoura crua", salad("cenoura crua", F, short = "cenoura"))
        rule(VERDURAS, "cenoura", veg("cenoura", F, boil(10), 8))
        rule(
            VERDURAS,
            "abobora cabotia|assada",
            Prep(Kind.VEG_COOKED, Noun("abóbora cabotiá", F, short = "abóbora"), title = "abóbora assada", cook = Cook("Asse {x} em pedaços no forno a 200 °C por cerca de 30 min", 30), raw = Raw.COOKED),
        )
        rule(VERDURAS, "abobora", veg("abóbora", F, boil(15), 10))
        rule(VERDURAS, "abobrinha", veg("abobrinha", F, boil(5), 5))
        rule(VERDURAS, "chuchu", veg("chuchu", M, boil(15), 10))
        rule(VERDURAS, "beterraba", veg("beterraba", F, boil(40), null))
        rule(VERDURAS, "brocolis", veg("brócolis", M, boil(5, steam), 4))
        rule(VERDURAS, "espinafre", veg("espinafre", M, boil(3, steam), 3))
        rule(VERDURAS, "pimentao vermelho", salad("pimentão vermelho", M, Flag.VINAGRETE))
        rule(VERDURAS, "pimentao", salad("pimentão", M, Flag.VINAGRETE))
        rule(VERDURAS, "cebolinha", plain(Kind.HERB, "cebolinha", F, raw = Raw.BOUGHT))
        rule(VERDURAS, "cebola", plain(Kind.ONION, "cebola", F, raw = Raw.BOUGHT))
        rule(VERDURAS, "quiabo", veg("quiabo", M, boil(8), 8))
        rule(VERDURAS, "vagem", veg("vagem", F, boil(8), 6))
        rule(VERDURAS, "pepino", salad("pepino", M))
        rule(VERDURAS, "berinjela", veg("berinjela", F, boil(10), 10))
        rule(VERDURAS, "alho", plain(Kind.GARLIC, "alho", M, raw = Raw.BOUGHT))
        rule(VERDURAS, "rucula", salad("rúcula", F))
        rule(VERDURAS, "agriao", salad("agrião", M))
        rule(VERDURAS, "acelga", salad("acelga", F))
        rule(VERDURAS, "salsinha|salsa", plain(Kind.HERB, "salsinha", F, raw = Raw.BOUGHT))
        rule(
            VERDURAS,
            "ervilha",
            Prep(Kind.VEG_COOKED, Noun("ervilha", F), cook = Cook("Aqueça {x} por cerca de 3 min", 3, dry = false), raw = Raw.COOKED),
        )
        rule(VERDURAS, "palmito", salad("palmito", M))

        // -------------------------------------------------------------------------------- frutas
        rule(
            FRUTAS,
            "banana terra",
            Prep(
                Kind.TUBER,
                Noun("banana-da-terra", F),
                title = "banana-da-terra assada",
                cook = Cook("Asse {x} com casca no forno a 200 °C por cerca de 25 min", 25),
                raw = Raw.COOKED,
                flags = setOf(Flag.SNACK_BASE),
            ),
        )
        rule(FRUTAS, "limao", Prep(Kind.ACID, Noun("suco de limão", M, short = "limão"), raw = Raw.BOUGHT, rawOf = "de limão"))
        rule(FRUTAS, "suco laranja", Prep(Kind.JUICE, Noun("suco de laranja", M, short = "suco"), raw = Raw.BOUGHT, rawOf = "de laranja"))
        rule(FRUTAS, "suco", Prep(Kind.JUICE, Noun("suco", M), raw = Raw.BOUGHT))
        rule(FRUTAS, "banana prata", fruit("banana-prata", F, PEEL, blends = true))
        rule(FRUTAS, "banana maca", fruit("banana-maçã", F, PEEL, blends = true))
        rule(FRUTAS, "banana", fruit("banana", F, PEEL, blends = true))
        rule(FRUTAS, "laranja", fruit("laranja", F, "$PEEL e separe em gomos"))
        rule(FRUTAS, "maca", fruit("maçã", F, WASH, blends = true))
        rule(FRUTAS, "mamao", fruit("mamão", M, CHOP, blends = true))
        rule(FRUTAS, "goiaba", fruit("goiaba", F, WASH, blends = true))
        rule(FRUTAS, "manga", fruit("manga", F, CHOP, blends = true))
        rule(FRUTAS, "abacaxi", fruit("abacaxi", M, CHOP))
        rule(FRUTAS, "melancia", fruit("melancia", F, CHOP))
        rule(FRUTAS, "abacate", fruit("abacate", M, CHOP, blends = true))
        rule(FRUTAS, "tangerina|mexerica", fruit("tangerina", F, "$PEEL e separe em gomos"))
        rule(FRUTAS, "uva|uvas", fruit("uvas", F, WASH, plural = true))
        rule(FRUTAS, "melao", fruit("melão", M, CHOP))
        rule(FRUTAS, "pera", fruit("pera", F, WASH))
        rule(FRUTAS, "morango|morangos", fruit("morango", M, WASH, blends = true))
        rule(FRUTAS, "caqui", fruit("caqui", M, WASH))
        rule(FRUTAS, "caju", fruit("caju", M, WASH))
        rule(FRUTAS, "kiwi", fruit("kiwi", M, PEEL))
        rule(FRUTAS, "ameixa", fruit("ameixa", F, WASH))

        // ----------------------------------------------------------------------- óleos e gorduras
        rule(OLEOS, "azeite", plain(Kind.OIL, "azeite", M, "azeite", Raw.NONE, Flag.OLIVE))
        rule(OLEOS, "oleo soja", plain(Kind.OIL, "óleo de soja", M, "óleo"))
        rule(OLEOS, "oleo", plain(Kind.OIL, "óleo", M))
        rule(OLEOS, "manteiga", plain(Kind.SPREAD, "manteiga", F))
        rule(OLEOS, "margarina", plain(Kind.SPREAD, "margarina", F))

        // ------------------------------------------------------------------ castanhas e sementes
        rule(OLEAGINOSAS, "pasta amendoim", plain(Kind.NUT_BUTTER, "pasta de amendoim", F))
        rule(OLEAGINOSAS, "amendoim", plain(Kind.NUT, "amendoim", M))
        rule(OLEAGINOSAS, "castanha para", plain(Kind.NUT, "castanha-do-pará", F, "castanha"))
        rule(OLEAGINOSAS, "castanha caju", plain(Kind.NUT, "castanha de caju", F, "castanha"))
        rule(OLEAGINOSAS, "castanha|castanhas", plain(Kind.NUT, "castanha", F))
        rule(OLEAGINOSAS, "girassol", plain(Kind.SEED, "semente de girassol", F, "semente"))
        rule(OLEAGINOSAS, "chia", plain(Kind.SEED, "chia", F))
        rule(OLEAGINOSAS, "linhaca", plain(Kind.SEED, "linhaça", F))
        rule(OLEAGINOSAS, "gergelim", plain(Kind.SEED, "gergelim", M))
        rule(OLEAGINOSAS, "semente abobora", plain(Kind.SEED, "semente de abóbora", F, "semente"))
        rule(
            OLEAGINOSAS,
            "pinhao",
            Prep(Kind.NUT, Noun("pinhão", M), cook = Cook("Cozinhe {x} na pressão por cerca de 30 min e descasque", 30, dry = false), raw = Raw.COOKED),
        )
    }
}
