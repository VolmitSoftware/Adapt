package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.DeathSave;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.preference.CommonPreferences;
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
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;

/**
 * Excavation leading Rift, third ability: when no other save catches a killing hit, dirt from your inventory or ender
 * chest is spent to blink you clear of it, as Void Skin does with a pearl. It ranks last among death saves, so it
 * never doubles another save on the same hit.
 */
public final class DirtBallast extends PairAbility<DirtBallast.Config> implements DeathSave {
  private static final Id DIRT = Id.minecraft("dirt");
  private static final int ORDER = 9;

  public DirtBallast(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("dirt"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().dirtByLevel, level), 1);
  }

  @Override
  public CommonPreferences.DeathSavePriority deathSavePriority(PlayerRef player) {
    return CommonPreferences.DeathSavePriority.LAST;
  }

  @Override
  public int defaultOrder() {
    return ORDER;
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || getActiveLevel(player) <= 0
        || e.finalDamage() < player.health() + player.absorption()
        || dirtOnHand(player) < byLevel(getConfig().dirtByLevel, getActiveLevel(player))) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    PlayerRef player = use.player();
    int cost = byLevel(getConfig().dirtByLevel, use.level());
    Loc to = clearing(player);
    if (e == null || to == null || dirtOnHand(player) < cost) {
      return Outcome.MISSED;
    }
    int taken = player.inventory().removeItem(DIRT, cost);
    player.enderChest().removeItem(DIRT, cost - taken);
    e.setCancelled(true);
    Loc from = player.location();
    player.teleport(to, TeleportCause.PLUGIN);
    player.setFallDistance(0F);
    BlockRef landed = to.world().blockAt(to.blockX(), to.blockY() - 1, to.blockZ());
    ExcavationFidelity.cue(this, to, "dirt_ballast", FxArgs.builder().flag("arrive", true).id("block", landed.type())
            .vector("direction", Vec3.fromRotation(to.yaw(), 0F)).build(), FxPriority.COMBAT, FxKind.FUNCTIONAL, player,
        (FxEmitter fx) -> fx.particle(Particles.REVERSE_PORTAL, 8, 0, 0.1D, 0, 0.3D, 0.05D));
    ExcavationFidelity.cue(this, from, "dirt_ballast", FxArgs.builder().vector("to", to.position()).integer("spent", cost)
            .build(), FxPriority.COMBAT, FxKind.FUNCTIONAL, player, (FxEmitter fx) -> {
          fx.particle(Particles.PORTAL, 24, 0, 1D, 0, 0.5D, 0.2D)
              .sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.8F, 0.9F);
          BlockStateRef dirt = AdaptApi.platform().host().items().blockState(DIRT);
          if (dirt != null) {
            fx.particle(Particles.blockCrack(dirt), 10, 0, 0.8D, 0, 0.3D, 0.05D);
          }
        });
    return Outcome.INSTANT;
  }

  private static int dirtOnHand(PlayerRef player) {
    return count(player.inventory()) + count(player.enderChest());
  }

  private static int count(InventoryRef inventory) {
    int total = 0;
    for (ItemRef item : inventory.contents()) {
      if (item != null && DIRT.equals(item.type())) {
        total += item.amount();
      }
    }
    return total;
  }

  /** Solid ground with two blocks of air above it a few blocks away and in sight, or null when none is found. */
  private Loc clearing(PlayerRef player) {
    Loc at = player.location();
    WorldRef world = player.world();
    Vec3 back = Vec3.fromRotation(at.yaw(), 0F).withY(0D).multiply(-1D);
    Loc eye = player.eyeLocation();
    double eyeHeight = eye.y() - at.y();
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
          if (inSight(world, eye, new Vec3(x + 0.5D, y + eyeHeight, z + 0.5D))) {
            return new Loc(world, x + 0.5D, y, z + 0.5D, at.yaw(), at.pitch());
          }
        }
      }
    }
    return null;
  }

  /** No solid block between your eyes and the spot's head height, so the blink never passes through a wall. */
  private static boolean inSight(WorldRef world, Loc eye, Vec3 head) {
    Vec3 from = eye.position();
    Vec3 path = head.subtract(from);
    double length = path.length();
    return length <= 0D || world.rayTraceBlock(from, path, length, false) == null;
  }

  @ConfigDescription("When no other save catches a killing hit, inventory or ender chest dirt blinks you clear.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Dirt from the inventory, then the ender chest, one save costs at levels 1, 2 and 3.", impact = "Lower values make saves cheaper.")
    int[] dirtByLevel = {24, 16, 8};
    @ConfigDoc(value = "Blocks the blink carries you.", impact = "Higher values carry you farther from the hit.")
    double blinkBlocks = 8D;

    public Config() {
      cooldownMillisByLevel = new long[]{45_000L, 30_000L, 20_000L};
    }
  }
}
