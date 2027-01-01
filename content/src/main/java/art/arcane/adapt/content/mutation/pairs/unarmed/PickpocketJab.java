package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.Minions;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.crafting.CraftingBackpacks;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedDisarm;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Unarmed leading Stealth, first ability: a sneaking bare-hand jab on a mob that has not noticed you lifts the item from
 * its hand, and you keep it as often as the mob would have dropped it.
 */
public final class PickpocketJab extends PairAbility<PickpocketJab.Config> {
  private final Map<UUID, Long> unseen = new ConcurrentHashMap<>();

  public PickpocketJab(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(cooldownMillis(level), 0), 1);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.LOW)
  public void spot(EntityDamageByEntityEvent e) {
    if (e.damager() instanceof PlayerRef player && getActiveLevel(player) > 0) {
      if (undetected(player, e.entity() instanceof LivingRef victim ? victim : null)) {
        unseen.put(player.uuid(), e.dispatchId());
      } else {
        unseen.remove(player.uuid());
      }
    }
  }

  /** Whether {@code victim} is a creature, not a player, that was not after {@code player} when the hit landed. */
  static boolean undetected(PlayerRef player, @Nullable LivingRef victim) {
    if (victim == null || victim instanceof PlayerRef) {
      return false;
    }
    LivingRef target = victim instanceof MobRef mob ? mob.target() : null;
    return target == null || !target.uuid().equals(player.uuid());
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void lift(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef victim)
        || victim instanceof PlayerRef || !player.isSneaking() || getActiveLevel(player) <= 0
        || !UnarmedKit.bareHanded(player) || Minions.isMinion(victim)) {
      return;
    }
    Long unseenHit = unseen.get(player.uuid());
    EquipmentSlot slot = UnarmedDisarm.heldSlot(victim);
    if (unseenHit != null && unseenHit == e.dispatchId() && slot != null
        && !CraftingBackpacks.isOpen(victim.equipment(slot))) {
      fire(player, victim, victim.location(), false, new Lift(slot, Mutations.farmed(player, victim)));
    }
  }

  /** The hand the jab lifts from; a farmed mob is disarmed without giving its item. */
  private record Lift(EquipmentSlot slot, boolean farmed) {
  }

  @Override
  public Outcome run(BlockUse use) {
    Lift lift = context(Lift.class);
    LivingRef victim = use.target();
    if (lift == null || victim == null || UnarmedDisarm.heldSlot(victim) != lift.slot()) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    ItemRef item = victim.equipment(lift.slot()).copy();
    boolean pocketed = !lift.farmed() && UnarmedDisarm.dropsTaken(victim, lift.slot());
    victim.setEquipment(lift.slot(), AdaptApi.platform().host().items().empty());
    if (pocketed) {
      UnarmedFx.flyIn(item, victim.location().add(0D, victim.height() * 0.6D, 0D), player);
      for (ItemRef rest : player.inventory().addItem(item)) {
        player.world().dropItem(player.location().position(), rest);
      }
      cue(player, FxCue.of(UnarmedDeclarations.cue("pickpocket")), FxPriority.COMBAT, FxKind.AESTHETIC, player,
          (FxEmitter fx) -> fx.sound(Sounds.ENTITY_ITEM_PICKUP, 0.6F, 1.3F));
    } else {
      crumble(player, victim, item);
    }
    return Outcome.INSTANT;
  }

  /** A lifted item that is not kept breaks apart in a curl of smoke at the mob's main hand. */
  private void crumble(PlayerRef player, LivingRef victim, ItemRef item) {
    Vec3 facing = victim.location().direction();
    Vec3 level = new Vec3(facing.x(), 0D, facing.z());
    Vec3 forward = level.lengthSquared() < 1.0E-6D ? new Vec3(0D, 0D, 1D) : level.normalize();
    Loc hand = victim.location().add(-forward.z() * 0.3D + forward.x() * 0.2D, victim.height() * 0.55D,
        forward.x() * 0.3D + forward.z() * 0.2D);
    Fx.cue(this, hand, new FxCue(UnarmedDeclarations.cue("pickpocket_crumble"), FxArgs.builder().id("item", item.type())
            .build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.itemCrack(item), 5, 0D, 0D, 0D, 0.08D, 0.06D)
            .particle(Particles.SMOKE, 2, 0D, 0.1D, 0D, 0.05D, 0.01D));
  }

  @ConfigDescription("A sneaking jab on a mob that has not noticed you lifts the item from its hand, pocketed as often as the mob would drop it.")
  public static class Config extends PairAbility.Config {
    public Config() {
      cooldownMillisByLevel = new long[]{8000L, 5500L, 3500L};
    }
  }
}
