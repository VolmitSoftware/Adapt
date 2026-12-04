package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityArmorUp;
import art.arcane.adapt.content.adaptation.agility.AgilityWindUp;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Brewing leading Agility, third ability: a Slowness or Bottled Fatigue splash of yours takes the legs out from under
 * what it hits. Nothing hit can jump for a few seconds, and players also lose the speed and armor Wind Up and
 * Armor-Up built. Air Dash keeps its own charges hidden, so those are left alone.
 */
public final class HobblingSplash extends PairAbility<HobblingSplash.Config> {
  private static final Set<Id> HOBBLES = Set.of(Id.minecraft("slowness"), Id.minecraft("mining_fatigue"));
  private static final Id JUMP_BOOST = Id.minecraft("jump_boost");
  private static final int NO_JUMP = 250;
  private final Map<UUID, Long> hobbledUntil = new ConcurrentHashMap<>();

  public HobblingSplash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cobweb"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().noJumpMillisByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().perTargetMillisByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PotionSplashEvent e) {
    PlayerRef thrower = e.isCancelled() ? null : Brews.brewerThrew(e.potion(), e.item());
    if (thrower != null && getActiveLevel(thrower) > 0 && Brews.carries(e.effects(), HOBBLES)) {
      fire(thrower, null, e.potion().location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PotionSplashEvent e = context(PotionSplashEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    long now = System.currentTimeMillis();
    hobbledUntil.values().removeIf((Long until) -> until < now);
    int ticks = (int) (byLevel(getConfig().noJumpMillisByLevel, use.level()) / 50L);
    int hobbled = 0;
    for (LivingRef living : e.affected().keySet()) {
      if (living.uuid().equals(use.player().uuid()) || hobbledUntil.getOrDefault(living.uuid(), 0L) > now
          || !canDamageTarget(use.player(), living)) {
        continue;
      }
      hobble(living, ticks);
      hobbledUntil.put(living.uuid(), now + byLevel(getConfig().perTargetMillisByLevel, use.level()));
      cue(living.location(), FxCue.of(BrewingDeclarations.Cues.SHACKLE), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
          (FxEmitter fallback) -> fallback
          .particle(Particles.ITEM_SLIME, 6, 0.3D, 0.1D, 0.3D, 0D, 0D));
      hobbled++;
    }
    return hobbled > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  /** Stops {@code living} jumping for {@code ticks} and strips a player's sprint buildup. */
  public static void hobble(LivingRef living, int ticks) {
    if (BrewingDeclarations.registered()) {
      Brews.mark(living, AdaptIds.Effects.HOBBLED, ticks, 1);
    } else {
      living.addEffect(EffectInstance.of(JUMP_BOOST, ticks, NO_JUMP).withParticles(false).withIcon(false));
    }
    if (living instanceof PlayerRef target) {
      AdaptAttributeService.get().removeAll(target, AgilityWindUp.ID.toString());
      AdaptAttributeService.get().removeAll(target, AgilityArmorUp.ID.toString());
    }
  }

  @ConfigDescription("Your Slowness or Fatigue splash stops what it hits from jumping and strips sprint buildup.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long targets cannot jump at levels 1, 2 and 3, in milliseconds.", impact = "Higher values pin targets longer.")
    long[] noJumpMillisByLevel = {2_000L, 3_000L, 4_000L};
    @ConfigDoc(value = "Time before the same target can be hobbled again, at levels 1, 2 and 3, in milliseconds.", impact = "Lower values hobble the same target more often.")
    long[] perTargetMillisByLevel = {20_000L, 16_000L, 12_000L};
  }
}
