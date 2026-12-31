package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Unarmed leading Nether, first ability: a Combo Chain run sets the target on fire, and punches on a burning target
 * restore food as Blaze Leech does.
 */
public final class FlintKnuckles extends PairAbility<FlintKnuckles.Config> {
  private static final Id EMBERS = LayerLook.declare(Id.adapt("unarmed/flint_embers"), LayerLook.NONE);
  private static final int FULL = 20;
  private final Map<UUID, Integer> punches = new ConcurrentHashMap<>();

  public FlintKnuckles(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("flint_and_steel"));
    requires(art.arcane.adapt.content.adaptation.unarmed.upgraded.UnbrokenCombo.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().stacksToIgniteByLevel, level), 1);
    statLore(v, byLevel(getConfig().punchesPerFeedByLevel, level), 2);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef victim)
        || getActiveLevel(player) <= 0 || !UnarmedKit.bareHanded(player) || UnarmedKit.combo(player) == null) {
      return;
    }
    fire(player, victim, victim.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef victim = use.target();
    PlayerRef player = use.player();
    if (victim == null) {
      return Outcome.MISSED;
    }
    if (victim.fireTicks() <= 0) {
      UnarmedFx.layer(player, EMBERS, UnarmedKit.stacks(player), null, 60, null);
      if (UnarmedKit.stacks(player) < byLevel(getConfig().stacksToIgniteByLevel, use.level())) {
        return Outcome.MISSED;
      }
      victim.setFireTicks(getConfig().burnTicks);
      punches.put(player.uuid(), 0);
      cue(victim.location().add(0D, 1D, 0D), FxCue.of(UnarmedDeclarations.cue("flint")), FxPriority.COMBAT, FxKind.AESTHETIC, player,
          (FxEmitter fx) -> fx
          .particle(Particles.FLAME, 10, 0.2D, 0.4D, 0.2D, 0.03D, 0D)
          .sound(Sounds.BLOCK_FIRE_AMBIENT, 0.8F, 1F));
      return Outcome.INSTANT;
    }
    int count = punches.merge(player.uuid(), 1, Integer::sum);
    if (count < byLevel(getConfig().punchesPerFeedByLevel, use.level()) || player.foodLevel() >= FULL) {
      return Outcome.MISSED;
    }
    punches.put(player.uuid(), 0);
    player.setFoodLevel(Math.min(FULL, player.foodLevel() + getConfig().food));
    player.setSaturation((float) Math.min(player.foodLevel(), player.saturation() + getConfig().saturation));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A Combo Chain run sets the target on fire, and punches on it while it burns restore food.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Combo stacks that set the target on fire at levels 1, 2 and 3.", impact = "Lower values ignite sooner.")
    int[] stacksToIgniteByLevel = {4, 3, 2};
    @ConfigDoc(value = "Punches on a burning target per food refill at levels 1, 2 and 3.", impact = "Lower values feed you more often.")
    int[] punchesPerFeedByLevel = {3, 2, 1};
    @ConfigDoc(value = "Ticks the target burns.", impact = "Higher values keep the target burning longer.")
    int burnTicks = 80;
    @ConfigDoc(value = "Food one refill gives, as Blaze Leech does.", impact = "Higher values feed you more.")
    int food = 1;
    @ConfigDoc(value = "Saturation one refill gives.", impact = "Higher values keep you full longer.")
    double saturation = 0.5D;
  }
}
