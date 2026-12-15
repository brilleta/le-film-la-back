package com.lefilmla.back.daily;

import java.util.Collection;
import java.util.List;

/**
 * Joker pris par un joueur connecté, avec le coût payé à ce moment-là : 0 pour les indices débloqués gratuitement
 * avant l'arrivée des jokers (migration V10), le prix du joker sinon.
 */
public record JokerUse(Joker joker, int cost) {

	public static JokerUse paid(Joker joker) {
		return new JokerUse(joker, joker.cost());
	}

	public static int penalty(Collection<JokerUse> uses) {
		return uses.stream().mapToInt(JokerUse::cost).sum();
	}

	public static List<Joker> jokers(Collection<JokerUse> uses) {
		return uses.stream().map(JokerUse::joker).toList();
	}
}
