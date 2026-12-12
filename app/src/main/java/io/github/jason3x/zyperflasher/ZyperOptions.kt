package io.github.jason3x.zyperflasher

/** Réglages lus par le service d'écriture EtchDroid (même processus que l'écran d'accueil). */
object ZyperOptions {
    /** true : relire la carte après l'écriture pour la comparer à l'image (par défaut). */
    @Volatile
    var verifyAfterWrite: Boolean = true

    /** Proposer aussi les pré-versions (release candidates) de ZyperOS. Désactivé : versions stables seulement. */
    @Volatile
    var includePrereleases: Boolean = false
}
