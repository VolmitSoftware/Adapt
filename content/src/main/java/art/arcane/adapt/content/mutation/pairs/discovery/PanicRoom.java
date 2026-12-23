package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryXpResist;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.TemporaryTerrain;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.ArrayList;
import java.util.List;

/**
 * Discovery leading Architect, second ability: when Experimental Resistance saves you, the mobs at your side are shoved
 * out and a tinted glass cell with a roof closes around you from the ground up, then crumbles a few seconds later.
 */
public final class PanicRoom extends PairAbility<PanicRoom.Config> {
  static final Id CUE = Id.adapt("discovery/panic_room");
  static final int LAYERS = 4;
  private static final Id GLASS = Id.minecraft("tinted_glass");

  private final TemporaryTerrain terrain = new TemporaryTerrain(this, "discovery-architect-panic-room");
  private final Subscription saves;

  public PanicRoom(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tinted_glass"));
    saves = DiscoveryXpResist.onSave(this::saved);
  }

  @Override
  protected void onRuntimeActivated() {
    terrain.start();
  }

  @Override
  public void unregister() {
    saves.cancel();
    terrain.stop();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(shellTicks(level) * 50L, 0), 1);
    statLore(v, onOff(true), 2);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  private void saved(DiscoveryXpResist.ResistSave save) {
    PlayerRef player = save.player();
    if (getActiveLevel(player) > 0) {
      fire(player, null, player.location(), false, save);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    if (context(DiscoveryXpResist.ResistSave.class) == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    BlockRef feet = player.world().blockAt(player.location());
    int level = use.level();
    shove(player, feet);
    HudStatus.cooldown(player, this, cooldownMillis(level));
    AdaptApi.scheduler().runAt(feet.location(), () -> close(player, feet, level), Math.max(1, getConfig().pushDelayTicks));
    return Outcome.QUIET;
  }

  /** Pushes every free mob in the eight cells beside the body (and in the body cells) out and away from the player. */
  void shove(PlayerRef player, BlockRef feet) {
    Box ring = new Box(feet.x() - 1D, feet.y(), feet.z() - 1D, feet.x() + 2D, feet.y() + 2D, feet.z() + 2D);
    Vec3 center = new Vec3(feet.x() + 0.5D, feet.y(), feet.z() + 0.5D);
    for (EntityRef entity : player.world().entitiesIn(ring, (EntityRef found) -> found instanceof MobRef)) {
      MobRef mob = (MobRef) entity;
      if (!mob.isValid() || TargetRules.claimed(mob) || !TargetRules.movable(player, mob)) {
        continue;
      }
      Vec3 away = mob.location().position().subtract(center).withY(0D);
      Vec3 push = away.lengthSquared() < 1.0E-6D ? player.location().direction().withY(0D) : away;
      if (push.lengthSquared() < 1.0E-6D) {
        push = new Vec3(1D, 0D, 0D);
      }
      mob.setVelocity(push.normalize().multiply(getConfig().pushStrength).withY(getConfig().pushLift));
    }
  }

  /** Centres the player on their block and lays the shell one layer a tick, floor first, all of it ending together. */
  private void close(PlayerRef player, BlockRef feet, int level) {
    if (!player.isOnline() || player.isDead()) {
      return;
    }
    Loc at = player.location();
    player.teleport(new Loc(at.world(), feet.x() + 0.5D, at.y(), feet.z() + 0.5D, at.yaw(), at.pitch()), TeleportCause.PLUGIN);
    int life = shellTicks(level);
    BlockStateRef glass = AdaptApi.platform().host().items().blockState(GLASS);
    List<List<BlockRef>> layers = layers(feet);
    cue(feet.location(), new FxCue(CUE, FxArgs.builder().flag("crack", false).integer("ticks", life).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.blockCrack(glass), 12, 0D, 1D, 0D, 0.8D, 0D)
            .sound(Sounds.BLOCK_GLASS_PLACE, 0.8F, 1.0F));
    for (int layer = 0; layer < layers.size(); layer++) {
      List<BlockRef> cells = layers.get(layer);
      boolean roof = layer == layers.size() - 1;
      int lasts = life - layer;
      AdaptApi.scheduler().runAt(feet.location(), () -> {
        lay(player, cells, glass, lasts);
        if (roof) {
          roofed(player, feet, level, glass);
        }
      }, layer + 1);
    }
  }

  private void lay(PlayerRef player, List<BlockRef> cells, BlockStateRef glass, int life) {
    List<TemporaryTerrain.BlockChange> changes = new ArrayList<>(cells.size());
    for (BlockRef cell : cells) {
      if (!taken(player, cell)) {
        changes.add(new TemporaryTerrain.BlockChange(cell, glass));
      }
    }
    terrain.place(player, changes, Math.max(1, life), new TemporaryTerrain.Rules(false, true, 0, false, false, null));
  }

  /** The roof is on: the chime, the top level's heal, and the crack when the shell ends. */
  private void roofed(PlayerRef player, BlockRef feet, int level, BlockStateRef glass) {
    sfx(feet.location().add(0.5D, 1D, 0.5D), Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.5F, 1.2F, FxKind.AESTHETIC, player);
    if (level >= getConfig().healLevel && player.isOnline() && !player.isDead()) {
      player.heal(getConfig().healAtLevel3);
    }
    int left = Math.max(1, shellTicks(level) - (LAYERS - 1));
    AdaptApi.scheduler().runAt(feet.location(), () -> cue(feet.location(),
        new FxCue(CUE, FxArgs.builder().flag("crack", true).integer("ticks", getConfig().crackTicks).build()), FxPriority.COMBAT,
        FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.blockCrack(glass), 16, 0D, 1D, 0D, 1D, 0D)
            .sound(Sounds.BLOCK_GLASS_BREAK, 0.4F, 1.0F)), left);
  }

  /** The 3 wide, 4 tall, 3 deep shell around the feet without the two body cells, floor layer first. */
  static List<List<BlockRef>> layers(BlockRef feet) {
    List<List<BlockRef>> layers = new ArrayList<>(LAYERS);
    for (int dy = -1; dy <= 2; dy++) {
      List<BlockRef> layer = new ArrayList<>(9);
      for (int dx = -1; dx <= 1; dx++) {
        for (int dz = -1; dz <= 1; dz++) {
          if (dx == 0 && dz == 0 && (dy == 0 || dy == 1)) {
            continue;
          }
          layer.add(feet.relative(dx, dy, dz));
        }
      }
      layers.add(layer);
    }
    return layers;
  }

  /** Whether a living thing other than the player stands in the cell, so it stays open. */
  private static boolean taken(PlayerRef player, BlockRef cell) {
    Box box = new Box(cell.x(), cell.y(), cell.z(), cell.x() + 1D, cell.y() + 1D, cell.z() + 1D);
    for (EntityRef entity : cell.world().entitiesIn(box.expand(1D),
        (EntityRef found) -> found instanceof LivingRef && !found.has(EntityTrait.DISPLAY))) {
      if (!entity.uuid().equals(player.uuid()) && entity.boundingBox().overlaps(box)) {
        return true;
      }
    }
    return false;
  }

  int shellTicks(int level) {
    return Math.max(LAYERS + 1, byLevel(getConfig().shellTicksByLevel, level));
  }

  @ConfigDescription("When Experimental Resistance saves you, mobs beside you are shoved away and a tinted glass cell with a roof closes around you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the shell stands at levels 1, 2 and 3, in ticks.", impact = "Higher values give more time to drink, eat or pearl out.")
    int[] shellTicksByLevel = {60, 80, 100};
    @ConfigDoc(value = "Health regained when the shell closes at the heal level.", impact = "Higher values heal more.")
    double healAtLevel3 = 4D;
    @ConfigDoc(value = "Level from which closing the shell heals.", impact = "Lower values heal at lower levels.")
    int healLevel = 3;
    @ConfigDoc(value = "Horizontal speed a mob beside you is pushed out with.", impact = "Higher values throw mobs farther from the shell.")
    double pushStrength = 0.6D;
    @ConfigDoc(value = "Upward speed added to the push.", impact = "Higher values lift pushed mobs off the ground.")
    double pushLift = 0.1D;
    @ConfigDoc(value = "Ticks between the push and the first layer of glass.", impact = "Higher values give mobs longer to clear the walls.")
    int pushDelayTicks = 2;
    @ConfigDoc(value = "Ticks the shards of a cracking shell take to fall and settle.", impact = "Higher values let the crack linger.")
    int crackTicks = 10;

    public Config() {
      cooldownMillisByLevel = new long[]{30_000L, 25_000L, 20_000L};
    }
  }
}
