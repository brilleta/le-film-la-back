package com.lefilmla.back.daily;

import java.util.List;

/**
 * Jokers de la partie et indices déjà révélés. Les images ne sont jamais données par leur URL : le front les demande
 * au back ({@code /hints/images/{joker}}), qui les sert déjà floutées ou recadrées.
 *
 * @param jokers tous les jokers, dans l'ordre des paliers
 * @param penalty points déjà retirés au score par les jokers pris
 * @param nextUnlockAt nombre d'essais qui débloque d'autres jokers, null s'il n'y en a plus
 * @param title titre masqué ({@code _} par lettre ou chiffre), si {@link Joker#TITLE} est pris
 * @param keywords mots-clés, si {@link Joker#KEYWORDS} est pris (null sinon)
 * @param tagline slogan ou début du synopsis, si {@link Joker#TAGLINE} est pris
 * @param characters personnages principaux, si {@link Joker#CHARACTERS} est pris (null sinon)
 */
public record Hints(List<JokerState> jokers, int penalty, Integer nextUnlockAt, String title, List<String> keywords,
		String tagline, List<String> characters) {

	/**
	 * @param unlocked palier atteint (et joker requis pris)
	 * @param available le film du jour a cette donnée (sinon le joker ne servirait à rien et ne peut pas être pris)
	 * @param image indice servi en image
	 */
	public record JokerState(Joker joker, int cost, int unlockAt, Joker requires, boolean image, boolean unlocked,
			boolean used, boolean available) {
	}
}
