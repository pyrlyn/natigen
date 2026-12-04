package io.github.pyrlyn.natigen.backend

/** The backends the CLI can choose from with `--backend <id>`. */
class BackendRegistry(backends: List<Backend>) {
    private val byId: Map<String, Backend> = backends.associateBy { it.id }

    init {
        require(byId.size == backends.size) { "duplicate backend id in ${backends.map { it.id }}" }
    }

    val ids: List<String> get() = byId.keys.sorted()

    val all: List<Backend> get() = ids.map { byId.getValue(it) }

    operator fun get(id: String): Backend? = byId[id]

    companion object {
        const val DEFAULT_BACKEND = "def"
    }
}
