package art.arcane.adapt.engine.xp;

/** An XP anti-farming rule a skill can override in its {@code xpProtections} table. */
public enum XpProtection {
  FRESHNESS,
  NOVELTY,
  EARNING_LIMITS,
  PLACED_BLOCKS,
  REPEAT_BLOCKS,
  SPAWNED_MOBS,
  COMBAT_BUDGET,
  ITEM_TRANSFER,
  UPGRADE_XP_CAP
}
