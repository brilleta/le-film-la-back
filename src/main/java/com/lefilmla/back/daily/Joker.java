package com.lefilmla.back.daily;

import com.lefilmla.back.exception.ConflictException;
import com.lefilmla.back.exception.ForbiddenException;
import java.util.Collection;

/**
 * Indices à la demande. Chacun se débloque après {@code unlockAt} essais et retire {@code cost} points au score d'une
 * partie gagnée ; {@code requires} : joker à avoir pris avant (version nette d'une image floue).
 */
public enum Joker {

	/** Titre masqué : lettres remplacées, espaces et ponctuation gardés. */
	TITLE(3, 100, null, false),
	/** Mots-clés TMDB (en anglais), noms masqués. */
	KEYWORDS(3, 75, null, false),
	/** Slogan, ou début du synopsis, noms masqués. */
	TAGLINE(5, 75, null, false),
	/** Personnages principaux, mots du titre masqués. */
	CHARACTERS(5, 100, null, false),
	/** Visage de la tête d'affiche, très flou. */
	FACE_BLURRED(8, 125, null, true),
	/** Affiche très floue. */
	POSTER_BLURRED(8, 125, null, true),
	/** Détail d'une image du film, recadré. */
	STILL(10, 125, null, true),
	/** Visage net de la tête d'affiche. */
	FACE(10, 100, FACE_BLURRED, true),
	/** Affiche moins floue. */
	POSTER(10, 100, POSTER_BLURRED, true);

	private final int unlockAt;

	private final int cost;

	private final Joker requires;

	private final boolean image;

	Joker(int unlockAt, int cost, Joker requires, boolean image) {
		this.unlockAt = unlockAt;
		this.cost = cost;
		this.requires = requires;
		this.image = image;
	}

	public int unlockAt() {
		return unlockAt;
	}

	public int cost() {
		return cost;
	}

	public Joker requires() {
		return requires;
	}

	public boolean isImage() {
		return image;
	}

	/** Débloqué par le nombre d'essais et, s'il y en a un, par le joker requis. */
	public boolean isUnlocked(int attempts, Collection<Joker> used) {
		return attempts >= unlockAt && (requires == null || used.contains(requires));
	}

	/** 409 {@code JOKER_USED} si déjà pris, 403 {@code HINT_LOCKED} s'il n'est pas débloqué. */
	public void checkUsable(int attempts, Collection<Joker> used) {
		if (used.contains(this)) {
			throw new ConflictException("JOKER_USED", "Joker déjà utilisé");
		}
		if (!isUnlocked(attempts, used)) {
			throw new ForbiddenException("HINT_LOCKED", "Indice pas encore débloqué");
		}
	}

	/** Palier suivant après {@code attempts} essais, ou null s'il n'y en a plus. */
	public static Integer nextUnlockAt(int attempts) {
		Integer next = null;
		for (Joker joker : values()) {
			if (joker.unlockAt > attempts && (next == null || joker.unlockAt < next)) {
				next = joker.unlockAt;
			}
		}
		return next;
	}
}
