package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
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
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stealth leading Axes, first ability: an unseen axe hit spreads a share of its Assassinate damage to the creatures in
 * the Cleave cone in front of you, not only the one you struck.
 */
public final class AmbushCleave extends PairAbility<AmbushCleave.Config> {
  private final Set<UUID> cleaving = ConcurrentHashMap.newKeySet();

  public AmbushCleave(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stone_axe"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().spreadByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().targetsByLevel, level), 2);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    Adaptation.MeleeContext combat = resolveMeleeContext(e, ItemKinds::isAxe);
    if (combat == null || cleaving.contains(combat.attacker().uuid())
        || !StealthKit.unseenBy(combat.attacker(), combat.target())) {
      return;
    }
    fire(combat.attacker(), combat.target(), combat.target().location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    PlayerRef player = use.player();
    LivingRef struck = use.target();
    if (e == null || struck == null) {
      return Outcome.MISSED;
    }
    double damage = e.damage() * byLevel(getConfig().spreadByLevel, use.level());
    int left = byLevel(getConfig().targetsByLevel, use.level());
    Loc eye = player.eyeLocation();
    Vec3 facing = eye.direction().withY(0).normalize();
    int hit = 0;
    cleaving.add(player.uuid());
    try {
      for (EntityRef entity : StealthCore.nearbyEntities(player.location(), getConfig().reach,
          (EntityRef candidate) -> candidate instanceof MobRef && !candidate.uuid().equals(struck.uuid()))) {
        LivingRef other = (LivingRef) entity;
        Vec3 to = other.location().position().subtract(player.location().position()).withY(0);
        if (other.isDead() || to.lengthSquared() > getConfig().reach * getConfig().reach
            || (to.lengthSquared() > 1.0E-4D && facing.dot(to.normalize()) < getConfig().coneDot)
            || isProtectedFriendly(player, other) || !canDamageTarget(player, other)) {
          continue;
        }
        other.damage(damage, player);
        cue(other.location().add(0, 1, 0), FxCue.of(StealthDeclarations.cue("ambush_cleave")), FxPriority.COMBAT, FxKind.AESTHETIC, player,
            (FxEmitter fx) -> fx
            .particle(Particles.SWEEP_ATTACK, 1, 0, 0, 0, 0D, 0D));
        if (++hit >= left) {
          break;
        }
      }
    } finally {
      cleaving.remove(player.uuid());
    }
    return hit > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  @ConfigDescription("An unseen axe hit spreads part of its damage to the creatures in front of you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the hit's damage each other creature takes at levels 1, 2 and 3.", impact = "Higher values cleave harder.")
    double[] spreadByLevel = {0.4D, 0.6D, 0.8D};
    @ConfigDoc(value = "Most other creatures hit at levels 1, 2 and 3.", impact = "Higher values cleave through bigger groups.")
    int[] targetsByLevel = {2, 3, 4};
    @ConfigDoc(value = "Reach of the cleave in blocks.", impact = "Higher values reach farther.")
    double reach = 3.5D;
    @ConfigDoc(value = "How wide the cone is, as the lowest facing dot a creature may sit at; 0 is a half circle.", impact = "Lower values make the cone wider.")
    double coneDot = 0.3D;
  }
}
