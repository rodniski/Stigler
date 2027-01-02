package app.stigler.core.model

/** Alergênicos e intolerâncias que o perfil pode marcar. Um alimento marcado sai do cardápio. */
enum class Allergen(val label: String) {
    LEITE("Leite"),
    LACTOSE("Lactose"),
    OVO("Ovo"),
    AMENDOIM("Amendoim"),
    CASTANHAS("Castanhas e nozes"),
    SOJA("Soja"),
    GLUTEN("Trigo e glúten"),
    PEIXE("Peixe"),
    CRUSTACEOS("Camarão e frutos do mar"),
    GERGELIM("Gergelim"),
}

/** Grupo do alimento. Serve para "o que não como" e para organizar as compras. */
enum class FoodGroup(val label: String) {
    CEREAIS("Cereais, pães e massas"),
    TUBERCULOS("Batatas e raízes"),
    LEGUMINOSAS("Feijões e grãos"),
    VERDURAS("Verduras e legumes"),
    FRUTAS("Frutas"),
    CARNE_BOVINA("Carne bovina"),
    CARNE_SUINA("Carne de porco"),
    AVES("Frango e aves"),
    MIUDOS("Miúdos"),
    PEIXES("Peixes e frutos do mar"),
    OVOS("Ovos"),
    LATICINIOS("Leite e derivados"),
    OLEAGINOSAS("Castanhas e sementes"),
    OLEOS("Óleos e gorduras"),
    OUTROS("Outros"),
}

/**
 * De onde veio a composição nutricional de um alimento.
 *
 * @property itemId código do item na fonte, quando existe.
 * @property license licença ou condição de uso do dado, como a fonte a declara.
 */
data class FoodSource(
    val name: String,
    val itemId: String? = null,
    val license: String,
    val url: String? = null,
)
