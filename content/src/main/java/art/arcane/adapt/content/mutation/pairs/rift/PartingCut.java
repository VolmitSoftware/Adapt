package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.decoy.DecoyPort;
import art.arcane.adapt.api.decoy.DecoySpec;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.rift.RiftCues;
import art.arcane.adapt.content.adaptation.rift.RiftVoidSkin;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Blink with a sword and your afterimage cuts the nearest hostile mob you leave behind. On a Voidborn save it
 * strikes the attacker instead.
 */
public final class PartingCut extends PairAbility<PartingCut.Config> {
  private static final Id CUE = Id.adapt("rift/parting_cut");

  private static final long ATTACKER_MEMORY_MILLIS = 1_000L;
  private final Map<UUID, Attack> lethal = new ConcurrentHashMap<>();

  public PartingCut(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stone_sword"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().damageShareByLevel, level), 0), 1);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || getActiveLevel(player) <= 0
        || !RiftVoidSkin.isLethalDamage(player.health(), e.finalDamage())) {
      return;
    }
    LivingRef attacker = attacker(e);
    if (attacker != null && attacker != player) {
      lethal.put(player.uuid(), new Attack(attacker, System.currentTimeMillis()));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    PlayerRef player = e.player();
    Attack attack = lethal.remove(player.uuid());
    if (getActiveLevel(player) > 0 && RiftBlinkShifts.blinked(e) && ItemKinds.isSword(player.inventory().mainHand())) {
      Loc from = RiftMoves.from(e);
      for (LivingRef foe : TargetRules.hostiles(this, player, from, getConfig().meleeReach, 1)) {
        fire(player, foe, from, false, e);
      }
      return;
    }
    if (attack == null || System.currentTimeMillis() - attack.at() > ATTACKER_MEMORY_MILLIS
        || getActiveLevel(player) <= 0 || !RiftMoves.isVoidSave(e)) {
      return;
    }
    fire(player, attack.attacker(), RiftMoves.from(e), false, e);
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    lethal.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerTeleportEvent e = context(PlayerTeleportEvent.class);
    LivingRef attacker = use.target();
    PlayerRef player = use.player();
    if (e == null || attacker == null || !attacker.isValid() || attacker.isDead()
        || !ItemKinds.isSword(player.inventory().mainHand())) {
      return Outcome.MISSED;
    }
    Loc image = RiftMoves.from(e);
    double reach = getConfig().reach;
    if (!attacker.location().sameWorld(image) || attacker.location().distanceSquared(image) > reach * reach
        || !TargetRules.harmable(this, player, attacker)) {
      return Outcome.MISSED;
    }
    double damage = player.attributeValue(Attributes.ATTACK_DAMAGE) * byLevel(getConfig().damageShareByLevel, use.level());
    if (!(damage > 0D)) {
      return Outcome.MISSED;
    }
    if (DecoyPort.current().available()) {
      DecoyPort.current().spawn(player, image, DecoySpec.builder(AdaptIds.EntityStyles.SHADOW_DOUBLE)
          .lifetimeTicks(12).mimicEquipment().hitsToBreak(1).build());
    }
    attacker.damage(damage, player);
    Loc at = attacker.location();
    cue(image, new FxCue(CUE, RiftCues.path(image, at.add(0D, 1D, 0D))), FxPriority.TRANSITION, FxKind.AESTHETIC,
        player, (FxEmitter cueFx) -> {
          cueFx.sound(Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 0.8F, 0.7F);
          Loc chest = at.add(0D, 1D, 0D);
          Vec3 toward = new Vec3(chest.x() - image.x(), 0D, chest.z() - image.z());
          RiftCues.tearRig(this, image.add(0D, 1D, 0D), toward, player, 1.9D, 0.7D, 12);
          RiftCues.threadRig(this, image.add(0D, 1.1D, 0D), chest, player);
          fx(chest, FxPriority.TRANSITION, FxKind.AESTHETIC, player).particle(Particles.SWEEP_ATTACK, 1, 0D, 0D, 0D, 0D, 0D);
        });
    return Outcome.INSTANT;
  }

  private static LivingRef attacker(EntityDamageByEntityEvent e) {
    EntityRef causing = e.causingEntity();
    if (causing instanceof LivingRef living) {
      return living;
    }
    return e.damager() instanceof LivingRef living ? living : null;
  }

  private record Attack(LivingRef attacker, long at) {
  }

  @ConfigDescription("Blink with a sword and your afterimage cuts the nearest hostile mob you leave behind. On a Voidborn save it strikes the attacker instead.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Reach of the afterimage on an ordinary blink in blocks.", impact = "Higher values reach enemies farther from the departure point.")
    double meleeReach = 4D;
    @ConfigDoc(value = "Share of your sword's attack damage the cut deals, at levels 1, 2 and 3.", impact = "Higher values cut harder.")
    double[] damageShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Farthest the attacker can be from where you stood for the cut to reach, in blocks.", impact = "Higher values let the after image cut ranged attackers farther away.")
    double reach = 8D;
  }
}
