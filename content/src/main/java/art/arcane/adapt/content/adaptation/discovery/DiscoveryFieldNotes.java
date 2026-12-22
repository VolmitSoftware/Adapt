/*------------------------------------------------------------------------------
 -   Adapt is a Skill/Integration plugin  for Minecraft Bukkit Servers
 -   Copyright (c) 2022 Arcane Arts (Volmit Software)
 -
 -   This program is free software: you can redistribute it and/or modify
 -   it under the terms of the GNU General Public License as published by
 -   the Free Software Foundation, either version 3 of the License, or
 -   (at your option) any later version.
 -
 -   This program is distributed in the hope that it will be useful,
 -   but WITHOUT ANY WARRANTY; without even the implied warranty of
 -   MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 -   GNU General Public License for more details.
 -
 -   You should have received a copy of the GNU General Public License
 -   along with this program.  If not, see <https://www.gnu.org/licenses/>.
 -----------------------------------------------------------------------------*/

package art.arcane.adapt.content.adaptation.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.skill.DiscoveryDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class DiscoveryFieldNotes extends SimpleAdaptation<DiscoveryFieldNotes.Config> {
  public static final Id ID = Id.adapt("discovery/field_notes");
  private static final double CAP_EPSILON = 1.0E-6D;
  private static final Id PLAYER = Id.minecraft("player");
  public static final PlayerPreference<CommonPreferences.Toggle> DAMAGE = CommonPreferences.toggle("species-damage", Text.key("adapt.discovery.preferences.discoveryfieldnotes.species-damage"), CommonPreferences.Toggle.ON);

  private final Map<UUID, Map<Id, Long>> observations = playerState();

  public DiscoveryFieldNotes() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("writable_book"));
    setInterval(4400);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("writable_book"))
        .key("challenge_discovery_fieldnotes_25")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("written_book"))
            .key("challenge_discovery_fieldnotes_100")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_discovery_fieldnotes_25", "discovery.field-notes.species", 25, 500);
    registerMilestone("challenge_discovery_fieldnotes_100", "discovery.field-notes.species", 100, 2000);
  }


  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, DAMAGE);
  }

  @Override
  public boolean scalesPastMaxLevel() {
    return false;
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(perSpeciesCap(getLevelPercent(level), getConfig().perSpeciesCapBase, getConfig().perSpeciesCapFactor), 1), 1);
    statLore(v, Format.f(firstKillXp(getLevelPercent(level), getConfig().firstKillXpBase, getConfig().firstKillXpFactor), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityDeathEvent e) {
    if (e.platformCancelled()) {
      return;
    }
    LivingRef victim = e.entity();
    PlayerRef killer = SpeciesNotes.notedKiller(victim);
    if (killer == null) {
      return;
    }

    Id species = victim.type();
    Loc where = victim.location().add(0, victim.height() * 0.5D, 0);
    AdaptApi.scheduler().runEntity(killer, () -> recordKillOwned(killer, species, where));
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    if (e.entity() instanceof PlayerRef defender && !AbilityDamage.fixed(e)) {
      guardOwned(defender, e);
      return;
    }
    if (!(e.entity() instanceof LivingRef victim) || victim instanceof PlayerRef || AbilityDamage.fixed(e)) {
      return;
    }

    PlayerRef attacker = SpeciesNotes.attacker(e.damager());
    if (attacker == null || attacker.uuid().equals(victim.uuid())) {
      return;
    }

    int level = preferenceEnabled(attacker, DAMAGE) ? getActiveLevel(attacker) : 0;
    if (level <= 0) {
      return;
    }

    double cap = perSpeciesCap(getLevelPercent(level), getConfig().perSpeciesCapBase, getConfig().perSpeciesCapFactor);
    double bonus = SpeciesNotes.bankedBonus(getPlayer(attacker), victim.type(), cap);
    if (bonus <= 0) {
      return;
    }
    bonus *= studyMultiplier(attacker, victim);

    e.setDamage(e.damage() + bonus);
  }

  /** Insight's masterwork study multiplier on {@code victim}; 1 when it is not studied. */
  private double studyMultiplier(PlayerRef attacker, LivingRef victim) {
    for (Adaptation<?> adaptation : getSkill().getAdaptations()) {
      if (adaptation instanceof DiscoveryInsight insight) {
        return insight.studyMultiplier(attacker.uuid(), victim.uuid());
      }
    }
    return 1D;
  }

  /** Masterworked: the bonus banked against the attacking species also comes off the hits that species lands. */
  private void guardOwned(PlayerRef defender, EntityDamageByEntityEvent e) {
    EntityRef damager = e.damager() instanceof ProjectileRef projectile ? projectile.shooter() : e.damager();
    if (!(damager instanceof LivingRef source) || source instanceof PlayerRef || !masterworked(defender)) {
      return;
    }
    int level = getActiveLevel(defender);
    if (level <= 0) {
      return;
    }
    double cap = perSpeciesCap(getLevelPercent(level), getConfig().perSpeciesCapBase, getConfig().perSpeciesCapFactor);
    double bonus = SpeciesNotes.bankedBonus(getPlayer(defender), source.type(), cap);
    if (bonus > 0) {
      e.setDamage(Math.max(0D, e.damage() - bonus));
    }
  }

  /** The joint-effect values of Field Guide, by placeholder. */
  public Map<String, String> fieldGuideValues() {
    return Map.of("factor", Format.f(Math.max(1D, getConfig().fieldGuideProgressFactor), 1));
  }

  public void recordKillOwned(PlayerRef killer, Id species, Loc where) {
    recordKill(killer, species, where, 1D);
  }

  /** Field Notes' kill record with its cap, what the kill banks scaled by {@code multiplier}. Owning thread of the killer. */
  public void recordKill(PlayerRef killer, Id species, Loc where, double multiplier) {
    int level = getActiveLevel(killer);
    if (level <= 0) {
      return;
    }

    PlayerProfile data = getPlayer(killer);
    SpeciesNotes.countKill(data, species);
    double cap = perSpeciesCap(getLevelPercent(level), getConfig().perSpeciesCapBase, getConfig().perSpeciesCapFactor);
    double plain = getConfig().bonusPerKill * Math.max(0D, multiplier);
    double increment = FieldGuide.banked(this, killer, species, getConfig().bonusPerKill) * Math.max(0D, multiplier);
    boolean guided = increment > plain;
    double before = SpeciesNotes.bankedBonus(data, species, cap);
    if (!SpeciesNotes.record(data, species, increment, cap)) {
      double after = SpeciesNotes.bankedBonus(data, species, cap);
      if (guided && after > before) {
        showGuided(killer, species, after, cap);
      }
      return;
    }

    data.addStat("discovery.field-notes.species", 1);
    xp(killer, firstKillXp(getLevelPercent(level), getConfig().firstKillXpBase, getConfig().firstKillXpFactor));
    FxArgs args = FxArgs.builder().entity("viewer", killer.uuid()).id("species", species)
        .number("bonus", SpeciesNotes.bankedBonus(data, species, cap)).flag("doubled", guided).build();
    cue(killer.location(), new FxCue(DiscoveryDeclarations.CUE_FIELD_NOTES, args),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, killer, (FxEmitter emitter) -> emitter
            .chord(Sounds.ITEM_BOOK_PAGE_TURN, 0.45F, 1.2F, Sounds.ENTITY_EXPERIENCE_ORB_PICKUP, 0.2F, 1.5F));
    if (guided) {
      guidedNotice(killer, species, SpeciesNotes.bankedBonus(data, species, cap), cap);
    }
    SpeciesNotes.firstKill(killer, species);
  }

  /**
   * Field Guide's doubled progress on a species already in the book: the notes panel turns up with the new bonus and a
   * second tick on the Adapt client, a line above the hotbar elsewhere.
   */
  private void showGuided(PlayerRef killer, Id species, double bonus, double cap) {
    FxArgs args = FxArgs.builder().entity("viewer", killer.uuid()).id("species", species).number("bonus", bonus)
        .flag("doubled", true).build();
    cue(killer.location(), new FxCue(DiscoveryDeclarations.CUE_FIELD_NOTES, args), FxPriority.GAMEPLAY, FxKind.AESTHETIC,
        killer, (FxEmitter emitter) -> emitter.sound(Sounds.ITEM_BOOK_PAGE_TURN, 0.35F, 1.3F));
    guidedNotice(killer, species, bonus, cap);
  }

  private void guidedNotice(PlayerRef killer, Id species, double bonus, double cap) {
    if (!HudStatus.capable(killer.uuid())) {
      HudStatus.show(killer, this, guidedLine(Format.capitalizeWords(species.path().replace('_', ' ')), bonus, cap,
          Math.max(1D, getConfig().fieldGuideProgressFactor)));
    }
  }

  /** The plain-tier line for a Field Guide kill: the species, its banked bonus of the cap, and the guide's factor. */
  static Text guidedLine(String species, double bonus, double cap, double factor) {
    return Text.key("adapt.discovery.field_notes.guided").withMarkup("species", species)
        .withMarkup("bonus", Format.f(bonus, 2)).withMarkup("cap", Format.f(cap, 2)).withMarkup("factor", Format.f(factor, 0));
  }

  /**
   * Credits one observation of a species: banks what one kill would, without the first-kill payout, at most once per
   * species per observation cooldown. False without Field Notes or Explorer's Luck, when the species is a player or the
   * cooldown runs.
   */
  public boolean observe(PlayerRef player, Id species) {
    double cap = SpeciesBank.cap(player);
    if (cap <= 0D || PLAYER.equals(species)) {
      return false;
    }
    long now = AdaptApi.clock().millis();
    Map<Id, Long> seen = observations.computeIfAbsent(player.uuid(), (UUID id) -> new ConcurrentHashMap<>());
    Long last = seen.get(species);
    if (last != null && now - last < getConfig().observeCooldownMillis) {
      return false;
    }
    seen.put(species, now);
    SpeciesNotes.record(getPlayer(player), species, getConfig().bonusPerKill, cap);
    return true;
  }

  /** The banked bonus against the species under the cap of the player's current level; 0 when unstudied. */
  public double bonus(PlayerRef player, Id species) {
    double cap = capFor(player);
    return cap <= 0D || PLAYER.equals(species) ? 0D : SpeciesNotes.bankedBonus(getPlayer(player), species, cap);
  }

  /** The banked bonus against the species as a share of the player's cap, 0 to 1. */
  public double notesShare(PlayerRef player, Id species) {
    double cap = capFor(player);
    return cap <= 0D ? 0D : Math.min(1D, bonus(player, species) / cap);
  }

  /** Whether the player has banked anything against the species. */
  public boolean hasNotes(PlayerRef player, Id species) {
    return studied(player, species);
  }

  /** Whether the player has a Field Notes record for the species; players are never one. */
  public static boolean studied(PlayerRef player, Id species) {
    PlayerProfile data = AdaptApi.players().find(player).orElse(null);
    return data != null && !PLAYER.equals(species) && SpeciesNotes.bankedBonus(data, species, Double.MAX_VALUE) > 0D;
  }

  /** Natural kills of the species the player has counted. */
  public static int kills(PlayerRef player, Id species) {
    PlayerProfile data = AdaptApi.players().find(player).orElse(null);
    return data == null ? 0 : SpeciesNotes.kills(data, species);
  }

  /** The per-species cap at the player's Field Notes level, or the level an upgrade lends it; 0 without one. */
  double capFor(PlayerRef player) {
    int level = Mutations.level(this, (Adaptation<?> held) -> held.getActiveLevel(player));
    return level <= 0 ? 0D : perSpeciesCap(getLevelPercent(level), getConfig().perSpeciesCapBase, getConfig().perSpeciesCapFactor);
  }

  /**
   * Whether the player's banked bonus against the species has reached the cap of their Field Notes level, or of the
   * level a Discovery upgrade lends it once Discovery is mutated.
   */
  public boolean capped(PlayerRef player, Id species) {
    double cap = capFor(player);
    return cap > 0D && SpeciesNotes.bankedBonus(getPlayer(player), species, cap) >= cap - CAP_EPSILON;
  }

  public static double perSpeciesCap(double levelPercent, double base, double factor) {
    return Math.max(0D, base + (levelPercent * factor));
  }

  static double bankTarget(double current, double increment, double cap) {
    return Math.min(cap, current + Math.max(0D, increment));
  }

  public static double firstKillXp(double levelPercent, double base, double factor) {
    return Math.max(0D, base + (levelPercent * factor));
  }


  @ConfigDescription("Your first kill of each mob species pays big XP and banks a small permanent damage bonus against that species.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls First Kill Xp Base for the Discovery Field Notes adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double firstKillXpBase = 120;
    @ConfigDoc(value = "Controls First Kill Xp Factor for the Discovery Field Notes adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double firstKillXpFactor = 240;
    @ConfigDoc(value = "Damage bonus banked against a species per kill until the cap is reached.", impact = "Higher values reach the per-species cap in fewer kills.")
    double bonusPerKill = 0.15;
    @ConfigDoc(value = "Field Guide Mastery: what a kill banks is multiplied by this while Insight is reading that species.", impact = "Higher values fill a species' notes in fewer kills; the cap does not move.")
    double fieldGuideProgressFactor = 2D;
    @ConfigDoc(value = "Controls Per Species Cap Base for the Discovery Field Notes adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double perSpeciesCapBase = 0.5;
    @ConfigDoc(value = "Controls Per Species Cap Factor for the Discovery Field Notes adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double perSpeciesCapFactor = 2.5;
    @ConfigDoc(value = "Least time between two observations of one species that bank notes, in milliseconds.", impact = "Lower values let watching a species fill its notes faster.")
    long observeCooldownMillis = 600_000L;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      maxLevel = 5;
      initialCost = 2;
    }
  }
}
