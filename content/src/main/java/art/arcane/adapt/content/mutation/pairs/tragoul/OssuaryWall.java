package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectSmartShape;
import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.adaptation.architect.upgraded.Skyhook;
import art.arcane.adapt.content.adaptation.tragoul.BloodCost;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCurseOfFrailty;
import art.arcane.adapt.content.adaptation.tragoul.TragoulSkeletalServant;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.TemporaryTerrain;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * TragOul leading Architect, first ability: sneak and swap hands with a block in your main hand and a rampart of that
 * block's look rises where you aim, as wide as your Master Builder face plus two and three high. It throws back
 * whatever it rises under, nobody can break it, and it sinks top row first when its time is up.
 */
public final class OssuaryWall extends PairAbility<OssuaryWall.Config> {
  private static final Id BONE_BLOCK = Id.minecraft("bone_block");
  private static final String[] NOT_A_LOOK = {"ice", "snow", "budding_amethyst", "infested_", "tnt", "redstone", "piston",
      "observer", "repeater", "comparator", "dispenser", "dropper", "target", "lever", "button", "pressure_plate", "rail",
      "door", "gate", "leaves", "sapling", "vine", "cactus", "bamboo", "sugar_cane", "kelp", "farmland", "dirt_path",
      "grass_block", "mycelium", "nylium", "sculk", "sponge", "magma", "fire", "powder", "anvil",
      "scaffolding", "dragon_egg", "dripstone", "lamp", "torch", "carpet", "cake", "head", "skull", "sign",
      "banner", "campfire", "lantern", "chain", "candle", "pot", "frogspawn", "cobweb", "coral", "turtle_egg"};
  private static final Set<String> FALLING = Set.of("sand", "red_sand", "suspicious_sand", "gravel", "suspicious_gravel");

  private final Map<UUID, BloodBuild.Standing> stands = playerState();
  private final BloodBuild build = new BloodBuild(this, "tragoul-ossuary-wall", stands);
  private Subscription captureSkip = Subscription.NONE;

  public OssuaryWall(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone_block"));
    requires(MasterBuilder.ID, CrimsonTide.ID);
  }

  @Override
  protected void onRuntimeActivated() {
    build.start();
    captureSkip = Skyhook.ignoreCaptured(build::owns);
  }

  @Override
  public void unregister() {
    captureSkip.cancel();
    captureSkip = Subscription.NONE;
    build.stop();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  /** The wall's whole life is the cooldown's first part: it counts from when the last row has sunk. */
  @Override
  public long cooldownMillis(int level) {
    Config c = getConfig();
    long ticks = byLevel(c.durationTicksByLevel, level) + c.riseDelayTicks + ((long) (c.height - 1) * c.sinkTicksPerRow);
    return super.cooldownMillis(level) + (ticks * 50L);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    Config c = getConfig();
    statLore(v, (3 + c.extraWidth) + " to " + c.maxWidth, 1);
    statLore(v, Format.duration(byLevel(c.durationTicksByLevel, level) * 50L, 0), 2);
    statLore(v, Format.f(byLevel(c.bloodHeartsByLevel, level), 0), 3);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerSwapHandItemsEvent e) {
    PlayerRef player = e.player();
    if (!player.isSneaking() || getActiveLevel(player) <= 0 || ArchitectBuilds.placedState(player.inventory().mainHand()) == null
        || !readyToFire(player)) {
      return;
    }
    if (fire(player, null, player.location(), false, e)) {
      e.setCancelled(true);
    }
  }

  /** Nothing breaks a wall cell: the break is refused before any tool or ability can take a drop from it. */
  @Handle(priority = EventPriority.HIGH)
  public void on(BlockBreakEvent e) {
    build.guard(e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Config c = getConfig();
    BlockRef aim = player.targetBlock(c.range);
    if (aim == null || aim.isAir()) {
      return Outcome.MISSED;
    }
    Vec3 look = player.eyeLocation().direction();
    boolean alongX = Math.abs(look.z()) >= Math.abs(look.x());
    List<List<BlockRef>> rows = plan(player, aim, width(player), alongX);
    if (rows.isEmpty() || !BloodCost.pay(player, byLevel(c.bloodHeartsByLevel, use.level()) * 2D, c.floorHearts * 2D, false)) {
      return Outcome.MISSED;
    }
    String toward = alongX ? (look.z() > 0D ? "north" : "south") : (look.x() > 0D ? "west" : "east");
    BlockStateRef state = lookOf(player.inventory().mainHand(), toward);
    throwBack(player, rows, alongX, look, byLevel(c.damageByLevel, use.level()));
    List<BloodBuild.Row> laid = new ArrayList<>(rows.size());
    for (int index = 0; index < rows.size(); index++) {
      List<TemporaryTerrain.BlockChange> changes = new ArrayList<>();
      for (BlockRef cell : rows.get(index)) {
        changes.add(new TemporaryTerrain.BlockChange(cell, state));
      }
      laid.add(new BloodBuild.Row(changes, c.riseDelayTicks + (index * c.riseTicksPerRow)));
    }
    int stand = byLevel(c.durationTicksByLevel, use.level()) + c.riseDelayTicks;
    TemporaryTerrain.Rules rules = new TemporaryTerrain.Rules(false, true, 0, true, true, null);
    build.raise(player, laid, rules, stand, c.sinkTicksPerRow);
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    Loc base = rows.get(0).get(0).center();
    int width = Math.max(1, rows.stream().mapToInt(List::size).max().orElse(1));
    cue(player, base, width, rows.size(), alongX, 0);
    AdaptApi.scheduler().runAt(base, () -> cue(player, base, width, rows.size(), alongX, 1), stand);
    addStat(player, "tragoul.ossuary-wall.walls", 1);
    return Outcome.QUIET;
  }

  /** Master Builder's face width at the player's level, plus the wall's extra width, within the cap. */
  private int width(PlayerRef player) {
    Config c = getConfig();
    MasterBuilder builder = owned(MasterBuilder.ID, MasterBuilder.class);
    int level = builder == null ? 1 : Math.max(1, Mutations.level(builder, (Adaptation<?> held) -> held.getActiveLevel(player)));
    int reach = builder == null ? 1 : MasterBuilder.scaledFaceReach(player, builder.getFaceReach(level));
    return Math.min(c.maxWidth, (reach * 2) + 1 + c.extraWidth);
  }

  /** The wall's cells, bottom row first: each column set on the ground near the aimed block, minus spots the player may not build on. */
  private List<List<BlockRef>> plan(PlayerRef player, BlockRef aim, int width, boolean alongX) {
    Config c = getConfig();
    WorldRef world = aim.world();
    List<List<BlockRef>> rows = new ArrayList<>();
    for (int up = 0; up < c.height; up++) {
      rows.add(new ArrayList<>());
    }
    for (int offset = -(width / 2); offset <= width / 2; offset++) {
      int x = aim.x() + (alongX ? offset : 0);
      int z = aim.z() + (alongX ? 0 : offset);
      int ground = ground(world, x, aim.y() + 1, z);
      if (ground == Integer.MIN_VALUE) {
        continue;
      }
      for (int up = 0; up < c.height && ground + up < world.maxHeight(); up++) {
        BlockRef cell = world.blockAt(x, ground + up, z);
        if ((cell.isAir() || cell.isReplaceable()) && !cell.isLiquid() && canBlockPlace(player, cell.location())) {
          rows.get(up).add(cell);
        }
      }
    }
    rows.removeIf(List::isEmpty);
    return rows;
  }

  /** The first open cell standing on a solid block, from a little above {@code y} down; MIN_VALUE when none. */
  private int ground(WorldRef world, int x, int y, int z) {
    Config c = getConfig();
    for (int at = y + c.snapUp; at >= y - c.snapDown; at--) {
      if (at - 1 < world.minHeight() || at >= world.maxHeight()) {
        continue;
      }
      BlockRef cell = world.blockAt(x, at, z);
      if ((cell.isAir() || cell.isReplaceable()) && !cell.isLiquid() && world.blockAt(x, at - 1, z).isSolid()) {
        return at;
      }
    }
    return Integer.MIN_VALUE;
  }

  /** Everything standing in the wall's cells or one block in front of them flies off, is hurt and takes the curse. */
  private void throwBack(PlayerRef player, List<List<BlockRef>> rows, boolean alongX, Vec3 look, double damage) {
    Config c = getConfig();
    int minX = Integer.MAX_VALUE;
    int minY = Integer.MAX_VALUE;
    int minZ = Integer.MAX_VALUE;
    int maxX = Integer.MIN_VALUE;
    int maxY = Integer.MIN_VALUE;
    int maxZ = Integer.MIN_VALUE;
    for (List<BlockRef> row : rows) {
      for (BlockRef cell : row) {
        minX = Math.min(minX, cell.x());
        minY = Math.min(minY, cell.y());
        minZ = Math.min(minZ, cell.z());
        maxX = Math.max(maxX, cell.x());
        maxY = Math.max(maxY, cell.y());
        maxZ = Math.max(maxZ, cell.z());
      }
    }
    double front = c.frontBlocks;
    double fromX = minX - (!alongX && look.x() > 0D ? front : 0D);
    double toX = maxX + 1D + (!alongX && look.x() <= 0D ? front : 0D);
    double fromZ = minZ - (alongX && look.z() > 0D ? front : 0D);
    double toZ = maxZ + 1D + (alongX && look.z() <= 0D ? front : 0D);
    WorldRef world = player.world();
    Loc from = player.location();
    for (EntityRef found : world.entitiesIn(new Box(fromX, minY, fromZ, toX, maxY + 1D, toZ),
        (EntityRef entity) -> entity instanceof LivingRef)) {
      LivingRef target = (LivingRef) found;
      if (target.uuid().equals(player.uuid()) || !target.isValid() || target.isDead() || TargetRules.claimed(target)
          || TragoulSkeletalServant.isServant(target) || !canDamageTarget(player, target)) {
        continue;
      }
      Loc at = target.location();
      boolean inFront = alongX
          ? (look.z() > 0D ? at.z() < minZ : at.z() >= maxZ + 1D)
          : (look.x() > 0D ? at.x() < minX : at.x() >= maxX + 1D);
      Vec3 away = inFront ? new Vec3(-look.x(), 0D, -look.z()) : new Vec3(at.x() - from.x(), 0D, at.z() - from.z());
      away = away.lengthSquared() < 1.0E-6D ? new Vec3(look.x(), 0D, look.z()) : away;
      Vec3 push = away.normalize().multiply(c.throwSpeed).add(0D, c.throwLift, 0D);
      target.setVelocity(push);
      AbilityDamage.deal(target, damage, player);
      TragoulCurseOfFrailty.curse(target, player, c.curseTicks);
    }
  }

  /** What the wall wears: the held block's look when it can stand as one, else bone, turned toward the player. */
  private BlockStateRef lookOf(ItemRef held, String toward) {
    ItemOps items = AdaptApi.platform().host().items();
    BlockStateRef state = ArchitectBuilds.placedState(held);
    if (state == null || !standsAsLook(state, items)) {
      state = items.blockState(BONE_BLOCK);
    }
    return facing(state, toward);
  }

  static boolean standsAsLook(BlockStateRef state, ItemOps items) {
    Id type = state.type();
    if (!Id.MINECRAFT.equals(type.namespace()) || !state.isSolid() || items.hasBlockEntity(type)) {
      return false;
    }
    String path = type.path();
    if (FALLING.contains(path) || path.endsWith("_bed")) {
      return false;
    }
    for (String banned : NOT_A_LOOK) {
      if (path.contains(banned)) {
        return false;
      }
    }
    return true;
  }

  /** Turns a facing block toward {@code toward} by Smart Shape's own rotation rule; other blocks stay as they are. */
  static BlockStateRef facing(BlockStateRef state, String toward) {
    if (state.property("facing") == null) {
      return state;
    }
    BlockStateRef turned = state;
    int options = ArchitectSmartShape.rotateData(state).options();
    for (int step = 0; step <= options; step++) {
      if (toward.equals(turned.property("facing"))) {
        return turned;
      }
      turned = ArchitectSmartShape.rotateData(turned).state();
    }
    return state;
  }

  private void cue(PlayerRef player, Loc base, int width, int height, boolean alongX, int phase) {
    Config c = getConfig();
    FxArgs args = FxArgs.builder().integer("width", width).integer("height", height).integer("axis", alongX ? 0 : 1)
        .integer("rise", c.riseTicksPerRow).integer("phase", phase).build();
    TragoulCues.play(this, base, TragOulDeclarations.CUE_OSSUARY_WALL, args, FxPriority.GAMEPLAY, player,
        (FxEmitter fx) -> {
          if (phase == 0) {
            fx.dustBurst(SkillMaterial.TRAGOUL_BLOOD, 10, width * 0.4D, 0.8F)
                .column(Particles.WHITE_ASH, 12, height)
                .chord(Sounds.BLOCK_BONE_BLOCK_PLACE, 0.8F, 0.6F, Sounds.BLOCK_BONE_BLOCK_PLACE, 0.8F, 0.8F,
                    Sounds.BLOCK_ANVIL_LAND, 0.3F, 0.5F);
          } else {
            fx.column(Particles.WHITE_ASH, 12, height).sound(Sounds.BLOCK_BONE_BLOCK_BREAK, 0.8F, 0.8F);
          }
        });
  }

  @ConfigDescription("Sneak and swap hands holding a block to raise a wall of that block where you look, paid for in blood. It throws back what it rises under and cannot be broken.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks added to Master Builder's face width, which is twice its reach plus one.", impact = "Higher values make a wider wall.")
    int extraWidth = 2;
    @ConfigDoc(value = "Widest the wall can be, in blocks.", impact = "Higher values allow wider walls and more cells at once.")
    int maxWidth = 9;
    @ConfigDoc(value = "Rows of blocks in the wall.", impact = "Higher values make a taller wall and more cells.")
    int height = 3;
    @ConfigDoc(value = "How far you can aim the wall, in blocks.", impact = "Higher values raise it from further off.")
    double range = 8D;
    @ConfigDoc(value = "How long the wall stands at levels 1, 2 and 3, in ticks, before it starts to sink.", impact = "Higher values keep the cover longer.")
    int[] durationTicksByLevel = {300, 400, 500};
    @ConfigDoc(value = "Damage to everything thrown back at levels 1, 2 and 3.", impact = "Higher values hurt thrown creatures more.")
    double[] damageByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Hearts of blood the wall costs at levels 1, 2 and 3, taken from Crimson Tide's reservoir first, then health.", impact = "Higher values make it dearer.")
    double[] bloodHeartsByLevel = {3D, 3D, 2D};
    @ConfigDoc(value = "Hearts of health the cost never takes you below.", impact = "Higher values stop the wall from being cast when low.")
    double floorHearts = 2D;
    @ConfigDoc(value = "Ticks the wall waits before its first row rises, so thrown creatures clear the cells.", impact = "Higher values give them longer to leave.")
    int riseDelayTicks = 2;
    @ConfigDoc(value = "Ticks between one row rising and the next.", impact = "Higher values make a slower rise.")
    int riseTicksPerRow = 2;
    @ConfigDoc(value = "Ticks between one row sinking and the next, top row first.", impact = "Higher values make a gentler sink.")
    int sinkTicksPerRow = 10;
    @ConfigDoc(value = "Blocks in front of the wall, toward you, whose creatures are also thrown back.", impact = "Higher values clear more ground in front.")
    double frontBlocks = 1D;
    @ConfigDoc(value = "Horizontal speed of a thrown creature, in blocks per tick.", impact = "Higher values throw farther.")
    double throwSpeed = 0.95D;
    @ConfigDoc(value = "Upward speed of a thrown creature, in blocks per tick.", impact = "Higher values throw higher.")
    double throwLift = 0.3D;
    @ConfigDoc(value = "Ticks Curse of Frailty lasts on thrown creatures.", impact = "Higher values keep them weakened longer.")
    int curseTicks = 100;
    @ConfigDoc(value = "Blocks above the aimed block a wall column may stand.", impact = "Higher values follow rising ground further.")
    int snapUp = 1;
    @ConfigDoc(value = "Blocks below the aimed block a wall column may stand.", impact = "Higher values follow falling ground further.")
    int snapDown = 3;

    public Config() {
      cooldownMillisByLevel = new long[]{30_000L, 25_000L, 20_000L};
    }
  }
}
