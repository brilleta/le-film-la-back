-- Jokers pris dans la partie : [{ "joker", "cost" }], dans l'ordre. Le coût est celui payé au moment de le prendre.
ALTER TABLE daily_game ADD COLUMN jokers JSONB NOT NULL DEFAULT '[]';

-- Parties en cours au passage aux jokers : les indices déjà débloqués gratuitement (slogan à 5 essais, affiche très
-- floue à 8, moins floue à 12) deviennent des jokers pris sans coût, pour ne rien retirer à ces joueurs.
UPDATE daily_game
SET jokers = CASE
    WHEN attempts >= 12 THEN '[{"joker":"TAGLINE","cost":0},{"joker":"POSTER_BLURRED","cost":0},{"joker":"POSTER","cost":0}]'
    WHEN attempts >= 8 THEN '[{"joker":"TAGLINE","cost":0},{"joker":"POSTER_BLURRED","cost":0}]'
    ELSE '[{"joker":"TAGLINE","cost":0}]'
END::jsonb
WHERE status = 'IN_PROGRESS' AND attempts >= 5;
