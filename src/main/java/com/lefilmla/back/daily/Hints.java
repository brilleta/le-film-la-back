package com.lefilmla.back.daily;

/**
 * Indices débloqués. L'affiche n'est jamais donnée par son URL : le front la demande au back
 * ({@code /hints/poster?level=}), qui la sert déjà floutée.
 *
 * @param tagline slogan du film, ou début du synopsis sans titre ni noms ; null tant que pas débloqué (ou absent)
 * @param posterLevel 0 (pas d'affiche), 1 (très floue) ou 2 (moins floue)
 * @param nextHintAt nombre d'essais qui débloque le prochain indice, null s'il n'y en a plus
 */
public record Hints(String tagline, int posterLevel, Integer nextHintAt) {
}
