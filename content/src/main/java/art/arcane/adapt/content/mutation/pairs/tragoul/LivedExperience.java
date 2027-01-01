package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.mutation.pairs.CombatTag;
import art.arcane.adapt.content.mutation.pairs.ExperiencePoints;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * TragOul leading Discovery, third ability: while you are below half health, the part of a hit that lands under that
 * line is paid from your experience points instead of your health, up to a health cap each fight. Hits from players are
 * only half paid. It spends experience and never grants any, and it is no death save: the cap is health.
 */
public final class LivedExperience extends PairAbility<LivedExperience.Config> {
  private final Map<UUID, Fight> fights = playerState();
  private Set<DamageCause> excluded = Set.of();

  public LivedExperience(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("experience_bottle"));
    requires(CrimsonTide.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().pointsPerHealthByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().capPerFightByLevel, level), 0), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    Set<DamageCause> causes = EnumSet.noneOf(DamageCause.class);
    for (String name : getConfig().excludedCauses) {
      try {
        causes.add(DamageCause.valueOf(name.trim().toUpperCase(Locale.ROOT)));
      } catch (IllegalArgumentException ignored) {
        // A cause this platform does not name is simply not excluded.
      }
    }
    excluded = Set.copyOf(causes);
  }

  /** After armour and before the death-save handlers, which run later. */
  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef player) || excluded.contains(e.cause())) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0 || preference(player, CommonPreferences.ENABLED) == CommonPreferences.Toggle.OFF) {
      return;
    }
    double hit = e.finalDamage();
    double line = player.maxHealth() * getConfig().healthLine;
    double below = Math.min(hit, Math.max(0D, line - (player.health() - hit)));
    if (!(hit > 0D) || !(below > 0D)) {
      return;
    }
    if (e instanceof EntityDamageByEntityEvent byEntity && SpeciesNotes.attacker(byEntity.damager()) != null) {
      below *= getConfig().playerShare;
    }
    Fight fight = fights.computeIfAbsent(player.uuid(), (UUID ignored) -> new Fight());
    if (CombatTag.since(player, CombatTag.Side.EITHER, false) > getConfig().fightWindowMillis) {
      fight.spent = 0D;
    }
    double perHealth = byLevel(getConfig().pointsPerHealthByLevel, level);
    double pay = Math.min(Math.min(below, byLevel(getConfig().capPerFightByLevel, level) - fight.spent),
        held(player) / perHealth);
    if (!(pay > 0D)) {
      return;
    }
    int points = ExperiencePoints.take(player, (int) Math.ceil(pay * perHealth));
    pay = Math.min(pay, points / perHealth);
    if (!(pay > 0D)) {
      return;
    }
    fight.spent += pay;
    e.setDamage(e.damage() * (hit - pay) / hit);
    fire(player, null, player.location(), false, points);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Integer points = context(Integer.class);
    TragoulCues.play(this, player.location(), TragOulDeclarations.CUE_LIVED_EXPERIENCE,
        FxArgs.builder().integer("points", points == null ? 0 : points).build(), FxPriority.COMBAT, player,
        (FxEmitter fx) -> {
          fx.particle(Particles.dust(SkillMaterial.ENCHANTING_EXPERIENCE, 0.8F), 6, 0.3D, 0.5D, 0.3D, 0D, 0D)
              .particle(Particles.dust(SkillMaterial.TRAGOUL_BLOOD, 0.8F), 4, 0.3D, 0.5D, 0.3D, 0D, 0D)
              .sound(Sounds.ENTITY_EXPERIENCE_ORB_PICKUP, 0.5F, 0.6F);
        });
    return Outcome.QUIET;
  }

  private static int held(PlayerRef player) {
    int level = Math.max(0, player.level());
    return ExperiencePoints.pointsAt(level)
        + Math.round(Math.max(0F, Math.min(1F, player.expProgress())) * ExperiencePoints.pointsToNext(level));
  }

  /** Health this fight has paid so far, for the player; 0 when none. */
  double spent(PlayerRef player) {
    Fight fight = fights.get(player.uuid());
    return fight == null ? 0D : fight.spent;
  }

  private static final class Fight {
    private double spent;
  }

  @ConfigDescription("While you are below half health, damage under that line is paid from your experience points instead of your health.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Experience points one health costs at levels 1, 2 and 3.", impact = "Lower values make a point of experience cover more health.")
    double[] pointsPerHealthByLevel = {20D, 15D, 10D};
    @ConfigDoc(value = "Most health the experience pays in one fight at levels 1, 2 and 3.", impact = "Higher values let a long fight be paid for longer.")
    double[] capPerFightByLevel = {10D, 15D, 20D};
    @ConfigDoc(value = "Share of maximum health below which hits are paid from experience.", impact = "Higher values start paying earlier in a fight.")
    double healthLine = 0.5D;
    @ConfigDoc(value = "Share of a hit from a player that experience pays.", impact = "Higher values make player hits cost more experience and less health.")
    double playerShare = 0.5D;
    @ConfigDoc(value = "Time after your last hit dealt or taken that ends a fight and resets the cap, in milliseconds.", impact = "Higher values make the cap last across longer pauses.")
    long fightWindowMillis = 10_000L;
    @ConfigDoc(value = "Damage causes experience never pays for.", impact = "Remove an entry to let experience pay that kind of damage.")
    List<String> excludedCauses = List.of("VOID", "KILL", "WORLD_BORDER", "SUICIDE");
  }
}
