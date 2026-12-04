package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.Wildgrowth;
import art.arcane.adapt.content.adaptation.hunter.HunterFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

/**
 * Hunter leading Herbalism, first ability: taking a hit with a flower in hand sends nearby bees at the attacker.
 * Wildgrowth, which stands in for Bee Shepherd, must be held.
 */
public final class SwarmCall extends PairAbility<SwarmCall.Config> {
  private static final Id BEE = Id.minecraft("bee");

  public SwarmCall(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bee_nest"));
    requires(Wildgrowth.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().beesByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef player) || getActiveLevel(player) <= 0
        || !(flower(player.inventory().mainHand()) || flower(player.inventory().offHand()))
        || HunterKit.level(player, Wildgrowth.ID) <= 0) {
      return;
    }
    LivingRef attacker = attacker(e.damager());
    if (attacker != null && !(attacker instanceof PlayerRef)) {
      fire(player, attacker, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef attacker = use.target();
    if (attacker == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    double radius = getConfig().beeRadius;
    int left = byLevel(getConfig().beesByLevel, use.level());
    int sent = 0;
    for (EntityRef entity : player.nearbyEntities(radius, radius, radius)) {
      if (left <= 0) {
        break;
      }
      if (entity instanceof MobRef bee && BEE.equals(entity.type()) && !bee.isDead()) {
        AdaptApi.scheduler().runEntity(bee, () -> bee.setTarget(attacker));
        left--;
        sent++;
      }
    }
    if (sent == 0) {
      return Outcome.MISSED;
    }
    cue(attacker.location().add(0D, attacker.height(), 0D), FxCue.of(HunterFidelity.CUE_SWARM_CALL), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter
        .burst(Particles.ANGRY_VILLAGER, 3, 0.3D));
    return Outcome.INSTANT;
  }

  private static @Nullable LivingRef attacker(EntityRef damager) {
    if (damager instanceof ProjectileRef projectile && projectile.shooter() instanceof LivingRef shooter) {
      return shooter;
    }
    return damager instanceof LivingRef living ? living : null;
  }

  private boolean flower(@Nullable ItemRef hand) {
    if (hand == null || hand.isEmpty()) {
      return false;
    }
    String id = hand.type().toString();
    for (String flower : getConfig().flowers) {
      if (flower.equals(id)) {
        return true;
      }
    }
    return false;
  }

  @ConfigDescription("Taking a hit with a flower in hand sends nearby bees at the attacker.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most bees sent at levels 1, 2 and 3.", impact = "Higher values send a bigger swarm.")
    int[] beesByLevel = {2, 4, 8};
    @ConfigDoc(value = "How far from you bees answer the call, in blocks.", impact = "Higher values call bees from farther away.")
    double beeRadius = 16D;
    @ConfigDoc(value = "Items that count as a flower in hand.", impact = "Adding ids lets more items call the swarm.")
    String[] flowers = {"minecraft:dandelion", "minecraft:poppy", "minecraft:blue_orchid", "minecraft:allium",
        "minecraft:azure_bluet", "minecraft:red_tulip", "minecraft:orange_tulip", "minecraft:white_tulip",
        "minecraft:pink_tulip", "minecraft:oxeye_daisy", "minecraft:cornflower", "minecraft:lily_of_the_valley",
        "minecraft:torchflower", "minecraft:sunflower", "minecraft:lilac", "minecraft:rose_bush", "minecraft:peony",
        "minecraft:pink_petals", "minecraft:wither_rose"};

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 10_000L};
    }
  }
}
