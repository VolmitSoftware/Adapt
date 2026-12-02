package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.WorldRef;

/**
 * Excavation leading Rift, third ability: with no ender pearl on you, a killing hit spends dirt from your ender chest
 * to blink you clear of it, as Void Skin does with a pearl.
 */
public final class DirtBallast extends PairAbility<DirtBallast.Config> {
  private static final Id DIRT = Id.minecraft("dirt");
  private static final Id ENDER_PEARL = Id.minecraft("ender_pearl");

  public DirtBallast(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("dirt"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().dirtByLevel, level), 1);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || getActiveLevel(player) <= 0
        || e.finalDamage() < player.health() + player.absorption() || player.inventory().contains(ENDER_PEARL, 1)
        || !player.enderChest().contains(DIRT, byLevel(getConfig().dirtByLevel, getActiveLevel(player)))) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    PlayerRef player = use.player();
    InventoryRef ender = player.enderChest();
    int cost = byLevel(getConfig().dirtByLevel, use.level());
    Loc to = clearing(player);
    if (e == null || to == null || !ender.contains(DIRT, cost)) {
      return Outcome.MISSED;
    }
    ender.removeItem(DIRT, cost);
    e.setCancelled(true);
    Loc from = player.location();
    player.teleport(to, TeleportCause.PLUGIN);
    player.setFallDistance(0F);
    ExcavationFidelity.cue(this, to, "dirt_ballast", FxArgs.EMPTY, FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter ignored) -> {
        });
    ExcavationFidelity.cue(this, from, "dirt_ballast", FxArgs.EMPTY, FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx
            .particle(Particles.PORTAL, 24, 0, 1D, 0, 0.5D, 0.2D)
            .sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.8F, 0.9F));
    return Outcome.INSTANT;
  }

  /** Solid ground with two blocks of air above it a few blocks away, or null when none is found. */
  private Loc clearing(PlayerRef player) {
    Loc at = player.location();
    WorldRef world = player.world();
    Vec3 back = Vec3.fromRotation(at.yaw(), 0F).withY(0D).multiply(-1D);
    double distance = getConfig().blinkBlocks;
    for (int turn = 0; turn < 8; turn++) {
      double angle = Math.toRadians(turn * 45D);
      double dx = (back.x() * Math.cos(angle)) - (back.z() * Math.sin(angle));
      double dz = (back.x() * Math.sin(angle)) + (back.z() * Math.cos(angle));
      int x = (int) Math.floor(at.x() + (dx * distance));
      int z = (int) Math.floor(at.z() + (dz * distance));
      for (int dy = 2; dy >= -3; dy--) {
        int y = at.blockY() + dy;
        if (world.blockAt(x, y - 1, z).isSolid() && world.blockAt(x, y, z).isPassable()
            && world.blockAt(x, y + 1, z).isPassable()) {
          return new Loc(world, x + 0.5D, y, z + 0.5D, at.yaw(), at.pitch());
        }
      }
    }
    return null;
  }

  @ConfigDescription("With no ender pearl, a killing hit spends ender chest dirt to blink you clear.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Dirt from the ender chest one save costs at levels 1, 2 and 3.", impact = "Lower values make saves cheaper.")
    int[] dirtByLevel = {64, 48, 32};
    @ConfigDoc(value = "Blocks the blink carries you.", impact = "Higher values carry you farther from the hit.")
    double blinkBlocks = 8D;

    public Config() {
      cooldownMillisByLevel = new long[]{60_000L, 60_000L, 60_000L};
    }
  }
}
