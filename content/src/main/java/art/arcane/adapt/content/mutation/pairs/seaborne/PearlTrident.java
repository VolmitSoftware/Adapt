package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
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
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.Thrown;
import art.arcane.adapt.api.projectile.ThrownHit;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Optional;

/** Seaborne leading Rift, second ability: a trident thrown with an ender pearl in the off hand carries you to its landing. */
public final class PearlTrident extends PairAbility<PearlTrident.Config> {
  private static final Id PEARL = Id.minecraft("ender_pearl");
  private static final DataKey<Byte> RIDER = DataKey.adapt("seaborne_pearl_trident", DataCodecs.BYTE);

  public PearlTrident(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ender_pearl"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, onOff(level >= getConfig().dryLevel), 1);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(ProjectileLaunchEvent e) {
    PlayerRef player = SeaborneKit.thrower(e.projectile());
    int level = player == null ? 0 : getActiveLevel(player);
    if (level <= 0 || !PEARL.equals(player.inventory().offHand().type())
        || (level < getConfig().dryLevel && !player.isInWater() && !player.isSwimming())) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(ProjectileHitEvent e) {
    ProjectileRef trident = e.projectile();
    PlayerRef player = SeaborneKit.thrower(trident);
    if (player == null || !trident.data().has(RIDER)) {
      return;
    }
    trident.data().remove(RIDER);
    Loc landing = e.hitEntity() != null ? e.hitEntity().location()
        : e.hitBlock() != null && e.hitFace() != null ? e.hitBlock().relative(e.hitFace()).center().add(0D, -0.5D, 0D)
        : trident.location();
    if (!player.isOnline() || !landing.sameWorld(player.location())) {
      return;
    }
    Loc from = player.location();
    player.teleport(landing.withRotation(from.yaw(), from.pitch()), TeleportCause.ENDER_PEARL);
    player.setFallDistance(0F);
    cue(landing.add(0D, 1D, 0D), new FxCue(SeaborneDeclarations.Cues.PEARL_RIDE, FxArgs.builder()
            .vector("from", from.position()).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .particle(Particles.PORTAL, 24, 0D, 0D, 0D, 0.6D, 0.2D)
        .sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.7F, 1.2F));
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileLaunchEvent e = context(ProjectileLaunchEvent.class);
    PlayerRef player = use.player();
    ItemRef pearl = player.inventory().offHand();
    if (e == null || !PEARL.equals(pearl.type())) {
      return Outcome.MISSED;
    }
    pearl.setAmount(pearl.amount() - 1);
    player.inventory().setOffHand(pearl.amount() <= 0 ? AdaptApi.platform().host().items().empty() : pearl);
    if (ThrownPort.current().available() && ride(player, e.projectile())) {
      return Outcome.INSTANT;
    }
    e.projectile().data().set(RIDER, (byte) 1);
    fx(player.location().add(0D, 1D, 0D), FxPriority.TRANSITION, FxKind.AESTHETIC, player)
        .particle(Particles.REVERSE_PORTAL, 12, 0D, 0D, 0D, 0.4D, 0.05D);
    return Outcome.INSTANT;
  }

  private boolean ride(PlayerRef player, ProjectileRef trident) {
    ItemRef item = trident.item();
    if (item == null || item.isEmpty()) {
      return false;
    }
    ItemRef carried = item.copy();
    Loc from = player.location();
    ThrownSpec spec = ThrownSpec.builder(AdaptIds.EntityStyles.THROWN_ITEM)
        .spin(0D)
        .gravity(0.05D)
        .drag(0.01D)
        .lifetimeTicks(getConfig().maxRideTicks)
        .onHit((ThrownHit hit) -> {
          hit.thrown().remove();
          AdaptApi.scheduler().runEntity(player, () -> land(player, carried, hit.at(), from));
        })
        .keeps(carried)
        .build();
    Optional<Thrown> thrown = ThrownPort.current().throwItem(player, carried.copy(), trident.location(),
        trident.velocity(), spec);
    if (thrown.isEmpty()) {
      return false;
    }
    if (!thrown.get().carry(player)) {
      thrown.get().remove();
      return false;
    }
    trident.remove();
    Fx.attach(this, thrown.get().entity(), FxCue.of(SeaborneDeclarations.Cues.PEARL_RIDE), FxKind.AESTHETIC, player);
    return true;
  }

  private void land(PlayerRef player, ItemRef carried, Loc landing, Loc from) {
    player.setFallDistance(0F);
    for (ItemRef left : player.inventory().addItem(carried)) {
      if (left != null && !left.isEmpty()) {
        player.world().dropItemNaturally(landing.position(), left);
      }
    }
    cue(landing.add(0D, 1D, 0D), new FxCue(SeaborneDeclarations.Cues.PEARL_RIDE, FxArgs.builder()
            .vector("from", from.position()).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .particle(Particles.PORTAL, 24, 0D, 0D, 0D, 0.6D, 0.2D)
        .sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.7F, 1.2F));
  }

  @ConfigDescription("Throw a trident with an ender pearl in your off hand and you arrive where it lands; the pearl is spent.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Level from which the throw works out of water.", impact = "Lower values let dry throws carry you sooner.")
    int dryLevel = 2;
    @ConfigDoc(value = "Longest ride on a thrown trident in ticks, where the owner can ride it.", impact = "Higher values allow longer throws to carry you.")
    int maxRideTicks = 100;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 10_000L};
    }
  }
}
