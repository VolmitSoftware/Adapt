package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedPressure;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Ranged leading Unarmed, first ability: arrow hits press Pressure Point's slowness and weakness into the target as a
 * punch would, and a punch soon after opens with the stacks a Combo Chain would have built, as bonus damage.
 */
public final class SofteningShot extends PairAbility<SofteningShot.Config> {
  static final Id PUNCH = Id.minecraft("entity.player.attack.weak");
  static final Id CLOTH = Id.minecraft("block.wool.hit");
  private final Map<UUID, Primed> primed = playerState();

  public SofteningShot(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().openingStacksByLevel, level), 1);
    statLore(v, Format.duration(getConfig().punchWindowTicks * 50D, 1), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void arrow(EntityDamageByEntityEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().projectiles);
    if (player == null || !(e.entity() instanceof LivingRef target) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, target, target.location(), false);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void punch(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || e.cause() != DamageCause.ENTITY_ATTACK || !(e.damager() instanceof PlayerRef player)
        || ItemKinds.isMelee(player.inventory().mainHand())) {
      return;
    }
    if (getActiveLevel(player) <= 0 || !(e.entity() instanceof LivingRef target) || !TargetRules.harmable(this, player, target)) {
      return;
    }
    Primed opening = primed.get(player.uuid());
    if (opening == null || !opening.target().equals(e.entity().uuid())
        || AdaptApi.clock().tick() - opening.tick() > getConfig().punchWindowTicks) {
      return;
    }
    primed.remove(player.uuid(), opening);
    e.setDamage(e.damage() + (opening.stacks() * getConfig().damagePerStack));
    if (TargetRules.movable(player, target)) {
      target.setVelocity(target.velocity().withY(getConfig().launchPerStack * opening.stacks()));
      Roots.daze(this, target, opening.stacks() * getConfig().stunPerStack, player);
    }
    cue(e.entity(), new FxCue(RangedPairCues.SOFTENING_SHOT, FxArgs.builder().integer("stacks", opening.stacks()).flag("cash", true).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.burst(Particles.CRIT, 4 + opening.stacks(), 0.3D));
  }

  @Override
  public Outcome run(BlockUse use) {
    if (!(use.target() instanceof LivingRef target) || !canDamageTarget(use.player(), target)) {
      return Outcome.MISSED;
    }
    UnarmedPressure.stack(target, UnarmedPressure.SLOWNESS, getConfig().maxSlownessAmplifier, getConfig().slownessTicks);
    UnarmedPressure.stack(target, UnarmedPressure.WEAKNESS, getConfig().maxWeaknessAmplifier, getConfig().weaknessTicks);
    primed.put(use.player().uuid(), new Primed(target.uuid(), AdaptApi.clock().tick(), byLevel(getConfig().openingStacksByLevel, use.level())));
    cue(target, new FxCue(RangedPairCues.SOFTENING_SHOT, FxArgs.builder().integer("stacks", byLevel(getConfig().openingStacksByLevel, use.level())).build()), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> emitter.particle(Particles.WAX_ON, 2, 0D, 1.2D, 0D, 0.05D, 0D)
            .chord(PUNCH, 0.5F, 0.8F, CLOTH, 0.4F, 0.9F));
    return Outcome.INSTANT;
  }

  private record Primed(UUID target, long tick, int stacks) {
  }

  @ConfigDescription("Your arrow slows and weakens its target. Follow with a punch to spend the stored pressure points, launch the monster and leave it dazed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How hard each stored pressure point lifts a punched monster.", impact = "Higher values launch the target higher.")
    double launchPerStack = 0.3D;
    @ConfigDoc(value = "Ticks of daze per pressure point spent.", impact = "Higher values give more time for the next attack.")
    int stunPerStack = 12;
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Combo stacks the opening punch counts as having at levels 1, 2 and 3.", impact = "Higher values make the opening punch hit harder.")
    int[] openingStacksByLevel = {1, 2, 3};
    @ConfigDoc(value = "Extra damage per opening stack, as a Combo Chain stack adds.", impact = "Higher values make the opening punch hit harder.")
    double damagePerStack = 0.5D;
    @ConfigDoc(value = "Ticks after the arrow hit in which a punch opens with the stacks.", impact = "Higher values give more time to close in.")
    int punchWindowTicks = 60;
    @ConfigDoc(value = "Highest slowness amplifier arrow hits build to.", impact = "Higher values slow harder.")
    int maxSlownessAmplifier = 2;
    @ConfigDoc(value = "Ticks of slowness each arrow hit gives.", impact = "Higher values keep the slow on longer.")
    int slownessTicks = 60;
    @ConfigDoc(value = "Highest weakness amplifier arrow hits build to.", impact = "Higher values weaken harder.")
    int maxWeaknessAmplifier = 1;
    @ConfigDoc(value = "Ticks of weakness each arrow hit gives.", impact = "Higher values keep the weakness on longer.")
    int weaknessTicks = 60;
  }
}
