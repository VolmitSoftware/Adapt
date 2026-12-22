package art.arcane.adapt.content.mutation.pairs.seaborne;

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
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

/** Seaborne leading Crafting, second ability: a thrown trident that hits mends itself with a prismarine shard. */
public final class TideMending extends PairAbility<TideMending.Config> {
  private static final Id SHARD = Id.minecraft("prismarine_shard");

  public TideMending(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("prismarine_shard"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().durabilityByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = SeaborneKit.thrower(e.damager());
    if (player == null || e.damage() <= 0D || !(e.entity() instanceof LivingRef target) || getActiveLevel(player) <= 0) {
      return;
    }
    ItemRef trident = ((ProjectileRef) e.damager()).item();
    if (trident == null || trident.isEmpty() || trident.isUnbreakable() || trident.damage() <= 0
        || !player.inventory().contains(SHARD, 1)) {
      return;
    }
    fire(player, target, target.location(), Mutations.farmed(player, target), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null || !(e.damager() instanceof ProjectileRef projectile)) {
      return Outcome.MISSED;
    }
    ItemRef trident = projectile.item();
    PlayerRef player = use.player();
    int points = byLevel(getConfig().durabilityByLevel, use.level());
    if (trident == null || trident.isUnbreakable() || trident.damage() <= 0 || points <= 0
        || (trident.damage() < points && !player.isSneaking()) || player.inventory().removeItem(SHARD, 1) <= 0) {
      return Outcome.MISSED;
    }
    ItemRef mended = trident.copy();
    mended.setDamage(Math.max(0, trident.damage() - points));
    projectile.setItem(mended);
    cue(projectile.location(),
        new FxCue(SeaborneDeclarations.Cues.TIDE_MEND, FxArgs.builder().entity("source", player.uuid()).build()),
        FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
        .particle(Particles.GLOW, 6, 0D, 0D, 0D, 0.3D, 0D)
        .sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.5F, 1.5F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Every damaging throw can use a prismarine shard to repair your trident. Shards wait for a full repair's worth of wear unless you crouch at impact.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Durability restored per prismarine shard at levels 1, 2 and 3.", impact = "Higher values mend tridents faster.")
    int[] durabilityByLevel = {8, 12, 20};
  }
}
