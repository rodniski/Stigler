package app.stigler.core.workout

/**
 * Padrão de movimento de um exercício. Serve para o Stig mostrar o gesto na tela do treino;
 * não entra em nenhuma conta. [OTHER] = não sabemos, e o Stig só segura o peso.
 */
enum class Movement {
    SQUAT,
    HINGE,
    PUSH_HORIZONTAL,
    PUSH_VERTICAL,
    PULL_HORIZONTAL,
    PULL_VERTICAL,
    LATERAL_RAISE,
    CURL,
    TRICEPS,
    CORE_HOLD,
    CARRY,
    OTHER,
}
