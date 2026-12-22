package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Landshaper;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkPath;
import art.arcane.adapt.content.adaptation.rift.RiftTeleports;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Herbalism leading Excavation, third ability: sneak and swap hands with a shovel on natural soft ground to sink and
 * travel through soil, roots, logs and leaves, surfacing at the farthest standable spot ahead. Paid with Earthen Gut's
 * loam, or food when the bank is empty. Placed blocks, blocks the player may not break, stone and liquids stop it.
 */
public final class Rootway extends PairAbility<Rootway.Config> {
  static final String CUE = "rootway";

  public Rootway(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("mangrove_roots"));
    requires(Landshaper.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().rangeByLevel, level), 1);
    statLore(v, Format.duration(cooldownMillis(level), 1), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerSwapHandItemsEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || !player.isSneaking() || getActiveLevel(player) <= 0
        || !(ItemKinds.isShovel(player.inventory().mainHand()) || ItemKinds.isShovel(player.inventory().offHand()))) {
      return;
    }
    BlockRef under = player.location().world().blockAt(player.location().blockX(), player.location().blockY() - 1,
        player.location().blockZ());
    if (!soft(under.type()) || XpProvenance.isPlayerPlaced(under)) {
      return;
    }
    if (fire(player, null, player.location(), false, e)) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int level = use.level();
    Loc origin = player.location();
    Vec3 heading = origin.direction().withY(0D);
    if (heading.lengthSquared() <= 1.0E-4D) {
      return Outcome.MISSED;
    }
    Loc exit = trace(player, origin, heading.normalize(), byLevel(getConfig().rangeByLevel, level));
    if (exit == null) {
      return Outcome.MISSED;
    }
    Loc arrival = RiftBlink.admitPredicted(this, player, origin, exit);
    if (arrival == null || !RiftBlinkPath.isSafeDestination(arrival, player.height()) || !pay(player)) {
      return Outcome.MISSED;
    }
    RiftTeleports.blinking(player, arrival);
    player.teleport(arrival, TeleportCause.PLUGIN);
    player.setVelocity(Vec3.ZERO);
    player.setFallDistance(0F);
    HudStatus.cooldown(player, this, cooldownMillis(level));
    addStat(player, "herbalism.rootway.travels", 1);
    Vec3 crossed = arrival.position().subtract(origin.position());
    cue(origin, 0, crossed);
    cue(arrival, 1, crossed);
    return Outcome.QUIET;
  }

  private void cue(Loc at, int phase, Vec3 crossed) {
    HerbalismFidelity.cue(this, at, CUE, FxArgs.builder().integer("phase", phase).vector("crossed", crossed).build(),
        FxPriority.COMBAT, FxKind.AESTHETIC, null, (FxEmitter fx) -> fx
            .particle(Particles.dust(SkillMaterial.EXCAVATION_SOIL, 1F), 10, 0D, 0.2D, 0D, 0.5D, 0.05D)
            .particle(Particles.dust(SkillMaterial.HERBALISM_ROOT, 0.8F), 6, 0D, 0.4D, 0D, 0.4D, 0.03D)
            .sound(phase == 0 ? Sounds.BLOCK_ROOTED_DIRT_BREAK : Sounds.BLOCK_GRAVEL_BREAK, 0.9F, 0.8F));
  }

  /** Loam from Earthen Gut, or food when the bank cannot cover it. */
  boolean pay(PlayerRef player) {
    EarthenGut gut = EarthenGut.of(this);
    if (gut != null && gut.spend(player, getConfig().loamCost)) {
      return true;
    }
    if (player.foodLevel() < getConfig().foodCost) {
      return false;
    }
    player.setFoodLevel(player.foodLevel() - getConfig().foodCost);
    return true;
  }

  /**
   * Marches along {@code heading} at foot level; every solid block met in the feet or head row must be passable earth.
   * The farthest column with a standable spot within reach of the march wins.
   */
  @Nullable Loc trace(PlayerRef player, Loc origin, Vec3 heading, int range) {
    WorldRef world = origin.world();
    int feet = origin.blockY();
    Loc best = null;
    for (int step = 1; step <= range; step++) {
      Vec3 at = origin.position().add(heading.multiply(step));
      int x = (int) Math.floor(at.x());
      int z = (int) Math.floor(at.z());
      if (!open(player, world.blockAt(x, feet, z)) || !open(player, world.blockAt(x, feet + 1, z))) {
        break;
      }
      Loc spot = surface(player, world, x, feet, z, origin);
      if (step >= getConfig().minDistance && spot != null) {
        best = spot;
      }
    }
    return best;
  }

  /** The lowest standable spot in the column from a little below the march up through passable earth. */
  private @Nullable Loc surface(PlayerRef player, WorldRef world, int x, int feet, int z, Loc origin) {
    for (int y = feet - getConfig().surfaceDown; y <= feet + getConfig().surfaceUp; y++) {
      if (y > feet && !open(player, world.blockAt(x, y + 1, z))) {
        return null;
      }
      Loc spot = new Loc(world, x + 0.5D, y, z + 0.5D, origin.yaw(), origin.pitch());
      if (world.blockAt(x, y - 1, z).isSolid() && RiftBlinkPath.isSafeDestination(spot, player.height())
          && (y >= feet || stepDown(player, world, x, y, feet, z))) {
        return spot;
      }
    }
    return null;
  }

  private boolean stepDown(PlayerRef player, WorldRef world, int x, int y, int feet, int z) {
    for (int yy = y; yy < feet; yy++) {
      if (!open(player, world.blockAt(x, yy, z))) {
        return false;
      }
    }
    return true;
  }

  /** Air, a plant you walk through, or passable natural earth the player may break. Liquids never. */
  boolean open(PlayerRef player, BlockRef block) {
    if (block.isLiquid()) {
      return false;
    }
    if (block.isAir() || (block.isPassable() && !block.isSolid())) {
      return true;
    }
    return passable(block) && !XpProvenance.isPlayerPlaced(block) && canBlockBreak(player, block.location());
  }

  /** Natural soil, roots, logs and leaves; leaves a player placed carry the persistent flag and never pass. */
  boolean passable(BlockRef block) {
    Id type = block.type();
    if (!type.isMinecraft()) {
      return false;
    }
    String path = type.path();
    if (soft(type) || getConfig().livingBlocks.contains(path)) {
      return true;
    }
    if (path.endsWith("_leaves")) {
      return !"true".equals(block.state().property("persistent"));
    }
    return path.endsWith("_log") && !path.startsWith("stripped_");
  }

  private boolean soft(Id type) {
    return type.isMinecraft() && getConfig().softBlocks.contains(type.path());
  }

  @ConfigDescription("Sneak and swap hands with a shovel to travel through soil, roots and trunks and surface ahead, paid with loam.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Farthest the travel reaches, in blocks, at levels 1, 2 and 3.", impact = "Higher values travel further.")
    int[] rangeByLevel = {12, 18, 24};
    @ConfigDoc(value = "Loam one travel costs.", impact = "Higher values drain the bank faster.")
    int loamCost = 4;
    @ConfigDoc(value = "Food one travel costs when the bank is short.", impact = "Higher values make travel without loam dearer.")
    int foodCost = 2;
    @ConfigDoc(value = "Shortest travel that still surfaces, in blocks.", impact = "Higher values refuse short hops.")
    int minDistance = 2;
    @ConfigDoc(value = "Blocks above foot level the travel may surface.", impact = "Higher values climb out of deeper ground.")
    int surfaceUp = 4;
    @ConfigDoc(value = "Blocks below foot level the travel may surface.", impact = "Higher values drop into lower ground.")
    int surfaceDown = 2;
    @ConfigDoc(value = "Natural soft ground the travel starts on and passes through.", impact = "Adding blocks opens more ground.")
    List<String> softBlocks = new ArrayList<>(List.of("dirt", "grass_block", "coarse_dirt", "podzol", "mycelium",
        "rooted_dirt", "sand", "red_sand", "gravel", "clay", "mud", "snow", "snow_block", "soul_soil", "soul_sand",
        "moss_block"));
    @ConfigDoc(value = "Roots and other living blocks the travel passes through, besides logs and leaves.", impact = "Adding blocks opens more of a forest.")
    List<String> livingBlocks = new ArrayList<>(List.of("mangrove_roots", "muddy_mangrove_roots", "hanging_roots"));

    public Config() {
      cooldownMillisByLevel = new long[]{8_000L, 6_000L, 4_000L};
    }
  }
}
