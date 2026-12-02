package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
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
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Set;

/**
 * Pickaxes leading Axes, third ability: a pickaxe hit on a silverfish, cave spider or endermite also strikes the
 * pests beside it in Cleave's cone.
 */
public final class HaftedPick extends PairAbility<HaftedPick.Config> {
  static final Set<Id> PESTS = Set.of(Id.minecraft("silverfish"), Id.minecraft("cave_spider"), Id.minecraft("endermite"));

  public HaftedPick(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_pickaxe"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().targetsByLevel, level), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player) || !PESTS.contains(e.entity().type())
        || !ItemKinds.isPickaxe(player.inventory().mainHand()) || getActiveLevel(player) <= 0 || e.damage() <= 0D) {
      return;
    }
    fire(player, e.entity(), e.entity().location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Vec3 eye = player.location().position();
    Vec3 facing = player.location().direction().withY(0D);
    if (facing.lengthSquared() < 1.0E-6D) {
      return Outcome.MISSED;
    }
    facing = facing.normalize();
    double radius = getConfig().radius;
    double minDot = Math.cos(Math.toRadians(getConfig().halfArcDegrees));
    double damage = e.damage() * byLevel(getConfig().shareByLevel, use.level());
    int left = byLevel(getConfig().targetsByLevel, use.level());
    int struck = 0;
    for (EntityRef entity : e.entity().nearbyEntities(radius, radius, radius)) {
      if (struck >= left) {
        break;
      }
      if (entity == e.entity() || !PESTS.contains(entity.type()) || !(entity instanceof LivingRef pest)
          || !entity.isValid() || entity.isDead() || !canPVE(player, entity)) {
        continue;
      }
      Vec3 toward = entity.location().position().subtract(eye).withY(0D);
      if (toward.lengthSquared() > 1.0E-6D && toward.normalize().dot(facing) < minDot) {
        continue;
      }
      pest.damage(damage, player);
      struck++;
    }
    if (struck == 0) {
      return Outcome.MISSED;
    }
    cue(e.entity().location().add(0, 0.4D, 0),
        new FxCue(PickaxesDeclarations.CUE_HAFTED_CLEAVE,
        FxArgs.builder().vector("direction", player.location().direction()).build()), FxPriority.COMBAT,
        FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
        .particle(Particles.SWEEP_ATTACK, 1, 0, 0, 0, 0D, 0D)
        .sound(Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 0.5F, 1.3F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A pickaxe hit on a cave pest also strikes the pests beside it in Cleave's cone.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the hit dealt to each other pest at levels 1, 2 and 3.", impact = "Higher values clear swarms faster.")
    double[] shareByLevel = {0.30D, 0.45D, 0.60D};
    @ConfigDoc(value = "Other pests struck per hit at levels 1, 2 and 3.", impact = "Higher values reach more of a swarm.")
    int[] targetsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Blocks around the target that other pests are struck within.", impact = "Higher values reach farther.")
    double radius = 3D;
    @ConfigDoc(value = "Half the width of the cone in degrees.", impact = "Higher values strike pests off to the side.")
    double halfArcDegrees = 60D;
  }
}
