package art.arcane.adapt.api.content;

import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.preference.PreferencePolicy;
import org.jetbrains.annotations.ApiStatus;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * What every skill config has. A skill's own config extends this and adds its XP amounts and rewards as public
 * fields. The file is {@code <data>/skills/<namespace>/<path>.toml}.
 */
@ApiStatus.AvailableSince("1.0.0")
public class SkillConfig {
  @ConfigDoc(value = "Server defaults and permitted choices for this skill's player preferences.", impact = "Each registered control can be locked or restricted without changing another player's saved choices.")
  public Map<String, PreferencePolicy> playerPreferences = new LinkedHashMap<>();
  @ConfigDoc(value = "Enables or disables this skill and everything registered under it.", impact = "Set to false to remove the skill from menus and stop its XP and adaptations.")
  public boolean enabled = true;
  @ConfigDoc(value = "Skill colour as #RRGGBB, used for its name and pages.", impact = "Leave empty for the colour the skill was written with.")
  public String skillColor = "";
  @ConfigDoc(value = "XP below which an award in this skill is not shown to the player.", impact = "Higher values hide more small awards from the XP ticker.")
  public double minXp = 100;
  @ConfigDoc(value = "Milliseconds between ticks of this skill, when it ticks.", impact = "Lower values react faster and cost more server time; 0 keeps the skill's own interval.")
  public long setInterval = 0L;
  @ConfigDoc(value = "Scales every gameplay XP award of this skill, before anti-farming rules and boosts.", impact = "2 doubles it, 0.5 halves it and 0 stops it. XP from orbs and admin grants is not scaled. Hot-reloadable.")
  public double xpMultiplier = 1D;
  @ConfigDoc(value = "Multipliers for single XP sources of this skill, keyed by source name: one of the skill's own sources, an adaptation's id path for XP its adaptations and upgrades pay, or general for unlabelled XP.", impact = "0 stops that source and 0.5 halves it, on top of xpMultiplier. Sources left out pay as normal. Hot-reloadable.")
  public Map<String, Double> xpSources = new LinkedHashMap<>();
  @ConfigDoc(value = "Per-skill overrides of the XP anti-farming rules, each inherit, on or off.", impact = "inherit follows xpProtections in adapt.toml, on applies the rule to this skill even when xpProtections is false, off pays this skill's XP without it. Hot-reloadable.")
  public XpProtections xpProtections = new XpProtections();

  /** The anti-farming rules one skill can opt into or out of; each value is {@code inherit}, {@code on} or {@code off}. */
  public static class XpProtections {
    @ConfigDoc(value = "Default for every rule below that is left at inherit.", impact = "off turns every protection off for this skill, on turns every one on; a rule set to on or off wins over it.")
    public String all = "inherit";
    @ConfigDoc(value = "Skill freshness and repeat-reward staleness decay.", impact = "off stops repeated awards of this skill from paying less over time.")
    public String freshness = "inherit";
    @ConfigDoc(value = "Novelty, stillness and field-cycle decay.", impact = "off pays full XP when the player stays in one spot or harvests the same small field.")
    public String novelty = "inherit";
    @ConfigDoc(value = "The per-minute XP earning limits.", impact = "off lets this skill pay past the skill, player and absolute limits without using them up.")
    public String earningLimits = "inherit";
    @ConfigDoc(value = "No XP for placed, replaced or bone-mealed blocks.", impact = "off pays this skill and its upgrades for player-placed and bone-mealed blocks.")
    public String placedBlocks = "inherit";
    @ConfigDoc(value = "Less XP each time one block spot pays again, as with a stone generator.", impact = "off pays this skill full block XP however often one spot is mined.")
    public String repeatBlocks = "inherit";
    @ConfigDoc(value = "No XP for mobs from spawners, trial spawners, eggs, buckets, breeding and similar farms.", impact = "off pays this skill for those mobs like naturally spawned ones. Minions, grave mobs and the killer's pets still pay nothing.")
    public String spawnedMobs = "inherit";
    @ConfigDoc(value = "The per-victim combat XP budget.", impact = "off pays every point of damage, even on a mob already hit for its full health.")
    public String combatBudget = "inherit";
    @ConfigDoc(value = "The item transfer XP allowance of about one stack per material and window.", impact = "off pays every item moved.")
    public String itemTransfer = "inherit";
    @ConfigDoc(value = "The per-minute cap on XP from this skill's upgrades.", impact = "off lets this skill's upgrades pay without the upgradeXpPerMinute cap.")
    public String upgradeXpCap = "inherit";
  }
}
