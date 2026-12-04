package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.TragoulPlagueBearer;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.RegistryLookup;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * TragOul leading Brewing, first ability: a mob you kill while it carries a harmful effect other than the Poison and
 * Wither that Plague Bearer already spreads passes part of each effect's remaining time on to the nearest mobs.
 */
public final class PlagueVintner extends PairAbility<PlagueVintner.Config> {
  private static final Set<Id> BEARER_EFFECTS = Set.of(Id.minecraft("poison"), Id.minecraft("wither"));

  public PlagueVintner(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("dragon_breath"));
    requires(TragoulPlagueBearer.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().hostsByLevel, level), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    if (killer != null && getActiveLevel(killer) > 0 && LanceShots.level(killer, TragoulPlagueBearer.ID) > 0
        && !spreadable(e.entity()).isEmpty()) {
      fire(killer, null, e.entity().location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDeathEvent death = context(EntityDeathEvent.class);
    if (death == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    LivingRef corpse = death.entity();
    List<EffectInstance> effects = spreadable(corpse);
    List<LivingRef> hosts = hosts(player, corpse, byLevel(getConfig().hostsByLevel, use.level()));
    if (effects.isEmpty() || hosts.isEmpty()) {
      return Outcome.MISSED;
    }
    double share = byLevel(getConfig().shareByLevel, use.level());
    Rgb tint = EffectTints.of(effects.get(0).type());
    Loc source = corpse.location().add(0D, corpse.height() * 0.6D, 0D);
    for (LivingRef host : hosts) {
      AdaptApi.scheduler().runEntity(host, () -> {
        if (!host.isValid() || host.isDead()) {
          return;
        }
        for (EffectInstance effect : effects) {
          int ticks = (int) Math.max(1L, Math.round(effect.durationTicks() * share));
          host.addEffect(EffectInstance.of(effect.type(), ticks, effect.amplifier()));
        }
        Loc landing = host.location().add(0D, host.height() * 0.6D, 0D);
        TragoulCues.play(this, landing, TragOulDeclarations.CUE_PLAGUE_VINTNER,
            TragoulCues.toward(landing, source).color("tint", tint).build(), FxPriority.COMBAT, player,
            (FxEmitter fx) -> fx.burst(Particles.WITCH, 6, 0.3D));
      });
    }
    return Outcome.INSTANT;
  }

  private List<EffectInstance> spreadable(LivingRef corpse) {
    RegistryLookup registries = AdaptApi.platform().host().registries();
    List<EffectInstance> spreadable = new ArrayList<>();
    for (EffectInstance effect : corpse.effects()) {
      if (!effect.isInfinite() && effect.durationTicks() >= getConfig().minimumTicks
          && !BEARER_EFFECTS.contains(effect.type())
          && registries.effectCategory(effect.type()) == EffectCategory.HARMFUL) {
        spreadable.add(effect);
      }
    }
    return spreadable;
  }

  private List<LivingRef> hosts(PlayerRef player, LivingRef corpse, int most) {
    Loc at = corpse.location();
    double radius = getConfig().radius;
    List<LivingRef> found = new ArrayList<>();
    for (EntityRef entity : at.world().nearbyEntities(at.position(), radius, radius, radius)) {
      if (entity instanceof LivingRef living && living.has(EntityTrait.ENEMY)
          && LanceShots.lanceable(this, player, corpse, living)) {
        found.add(living);
      }
    }
    found.sort((LivingRef a, LivingRef b) -> Double.compare(a.location().distanceSquared(at),
        b.location().distanceSquared(at)));
    return found.size() > most ? new ArrayList<>(found.subList(0, most)) : found;
  }

  @ConfigDescription("Kills on mobs under harmful effects pass part of each effect's remaining time on to nearby mobs.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of each effect's remaining time passed on at levels 1, 2 and 3.", impact = "Higher values make the passed effects last longer.")
    double[] shareByLevel = {0.3D, 0.5D, 0.7D};
    @ConfigDoc(value = "Most mobs that catch the effects at levels 1, 2 and 3.", impact = "Higher values spread the sickness wider.")
    int[] hostsByLevel = {2, 3, 4};
    @ConfigDoc(value = "Blocks around the corpse in which mobs catch the effects.", impact = "Higher values reach mobs further away.")
    double radius = 8D;
    @ConfigDoc(value = "Shortest remaining time, in ticks, an effect needs to be passed on.", impact = "Higher values skip effects that are nearly over.")
    int minimumTicks = 20;
  }
}
