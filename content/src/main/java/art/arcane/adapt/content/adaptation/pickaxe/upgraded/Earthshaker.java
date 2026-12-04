package art.arcane.adapt.content.adaptation.pickaxe.upgraded;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.MutationCue;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeBore;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeDeepCore;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeMiningBoost;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeObsidianRush;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeVein;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.api.world.BuildResult;
import art.arcane.adapt.content.fx.TradeLooks;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

import static art.arcane.adapt.api.world.BlockFlag.VEIN_MINED;


/**
 * Tunnel Bore, Deep Core and Obsidian Rush fused: mining stone, deepslate or obsidian bores the 3 by 3 face around it,
 * and deepslate and obsidian mine at the speed of stone, where the version has the break speed attribute. Hands out
 * Prospector's Charges, which open a rough sphere of stone around the wall they are pressed into.
 */
public class Earthshaker extends SkillUpgrade<Earthshaker.Config> {
  private static final double BLAST_RIPPLE = 4D;
  private static final int FUSE_BEAT_TICKS = 10;
  public static final Id ID = Id.adapt("pickaxe/upgrade/earthshaker");

  private static final double STONE_HARDNESS = 1.5D;
  private static final int FACE = 3;

  private final boolean speedSupported =
      PlatformNeed.usable(List.of(PlatformNeed.attribute(Attributes.BLOCK_BREAK_SPEED)));
  private final PickaxeMiningBoost boost = new PickaxeMiningBoost(this, "stone-speed", Attributes.BLOCK_BREAK_SPEED,
      playerState());
  private final ProspectorsCharge charge;

  public Earthshaker() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("crying_obsidian"));
    charge = registerTool(new ProspectorsCharge(this));
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, FACE + "x" + FACE, 1);
    statLore(v, Format.pc(getSpeedShare(level), 0), 2);
    statLore(v, getConfig().durabilityPerBonusBlock, 3);
    statLore(v, getChargeRadius(level), 4);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    BlockRef origin = e.block();
    if (!bores(player, origin)) {
      return;
    }

    Id originType = origin.type();
    ItemRef tool = player.inventory().mainHand();
    List<BlockRef> targets = PickaxeBore.plane(this, player, origin, FACE, FACE, (Id type) -> boreable(type, tool));
    targets.removeIf(Mutations::farmed);
    if (!targets.isEmpty()) {
      AdaptApi.scheduler().runEntity(player, () -> bore(player, origin, originType, targets), 1);
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockDamageEvent e) {
    PlayerRef player = e.player();
    BlockRef block = e.block();
    Id type = block.type();
    ItemRef tool = player.inventory().mainHand();
    boolean hard = PickaxeDeepCore.DEEPSLATE_BLOCKS.contains(type)
        || (PickaxeObsidianRush.isRushTarget(type) && PickaxeObsidianRush.isRushPickaxe(tool));
    if (!speedSupported || !hard || !ItemKinds.isPickaxe(tool) || getConfig().boostDurationTicks <= 0) {
      boost.end(player);
      return;
    }

    BlockActionContext context = resolveInteractContext(player, block.location());
    double bonus = context == null ? 0D : stoneSpeedBonus(block.hardness()) * getSpeedShare(context.level());
    if (bonus <= 0D) {
      boost.end(player);
      return;
    }
    if (boost.surge(player, bonus, getConfig().boostDurationTicks)) {
      cue(player, MutationCue.BOON);
      cue(player.eyeLocation(), new FxCue(PickaxesDeclarations.CUE_QUARRY_SURGE, FxArgs.builder()
              .vector("direction", player.location().direction()).build()), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
          (FxEmitter fallback) -> fallback
          .particle(Particles.CRIT, 4, 0, 0.3, 0, 0.2, 0.05)
          .particle(Particles.ELECTRIC_SPARK, 3, 0, 0.3, 0, 0.2, 0.03));
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockDropItemEvent e) {
    if (!BonusBreaks.isActive(e.player()) || !charge.discards(e.player(), e.block(), e.brokenState().type())) {
      return;
    }
    for (ItemEntityRef item : e.items()) {
      item.remove();
    }
    e.items().clear();
  }

  /** Pays for the natural blocks a charge opened and reports how its batch ended. */
  void chargeDone(PlayerRef player, List<BlockRef> opened, BuildResult result, boolean putAway) {
    if (!opened.isEmpty()) {
      xpOnBlocks(player, opened, getConfig().xpPerBlock);
      addStat(player, "pickaxe.earthshaker.blocks-blasted", opened.size());
      cue(player, MutationCue.WORK);
    }
    String message = putAway ? TextFormat.RED + Text.key("adapt.tool.pickaxe.prospectors_charge.put_away").resolve() : switch (result.stop()) {
      case TOOL_WORN -> TextFormat.RED + Text.key("adapt.tool.pickaxe.prospectors_charge.worn").resolve();
      case PROTECTED, OUT_OF_REACH -> TextFormat.RED + Text.key("adapt.tool.pickaxe.prospectors_charge.protected").resolve();
      default -> TextFormat.GRAY + Text.key("adapt.tool.pickaxe.prospectors_charge.opened").withMarkup("blocks", String.valueOf(opened.size())).resolve();
    };
    HudStatus.show(player, message);
  }

  void fuseFx(PlayerRef player, BlockRef wall, @Nullable BlockRef charge, int fuseTicks) {
    if (charge != null) {
      burnFuse(player, charge, fuseTicks, 0);
      return;
    }
    FxAttach smoke = Fx.attach(this, player, new FxCue(PickaxesDeclarations.CUE_FUSE_SMOKE, FxArgs.builder()
        .vector("at", wall.center().position()).vector("direction", player.location().direction())
        .integer("ticks", fuseTicks).build()), FxKind.FUNCTIONAL, player);
    if (smoke.active()) {
      AdaptApi.scheduler().runEntity(player, smoke::end, Math.max(1L, fuseTicks));
      return;
    }
    timeline(wall.center(), FxKind.FUNCTIONAL, player)
        .duration(fuseTicks)
        .priority(FxPriority.GAMEPLAY)
        .cullRadius(32)
        .frame((fx, tick, progress) -> {
          fx.particle(Particles.SMOKE, 2, 0, 0.5D, 0, 0.15D, 0.01D);
          if (tick % 10 == 0) {
            fx.sound(Sounds.BLOCK_STONE_BREAK, 0.4F, (float) (0.8D + progress));
          }
        })
        .start();
  }

  /** The pressed charge's fuse burning down: its state steps toward the end and the spark-and-click beat quickens. */
  private void burnFuse(PlayerRef player, BlockRef charge, int fuseTicks, int elapsed) {
    if (elapsed >= fuseTicks || !PickaxesDeclarations.CHARGE.is(charge)) {
      return;
    }
    double progress = (double) elapsed / fuseTicks;
    PickaxesDeclarations.CHARGE.setState(charge, "fuse", Math.min(3, (int) (progress * 4.0D)));
    cue(charge.center(), new FxCue(PickaxesDeclarations.CUE_CHARGE_FUSE, FxArgs.builder()
            .number("pitch", 0.9D + progress).number("rise", 0.3D + (progress * 0.3D)).build()),
        FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, player,
        (FxEmitter fallback) -> fallback.particle(Particles.SMOKE, 2, 0, 0.3D, 0, 0.1D, 0.01D));
    int step = Math.max(2, (int) Math.round(FUSE_BEAT_TICKS * (1.0D - (progress * 0.7D))));
    AdaptApi.scheduler().runAt(charge.location(), () -> burnFuse(player, charge, fuseTicks, elapsed + step), step);
  }

  void blastFx(PlayerRef player, BlockRef center) {
    AxeFidelity.shock(center.center(), BLAST_RIPPLE, 1D, player);
    cue(center.center(), new FxCue(PickaxesDeclarations.CUE_BLAST, FxArgs.builder().id("block", center.type())
            .number("radius", BLAST_RIPPLE).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .particle(Particles.EXPLOSION, 1, 0, 0, 0, 0, 0)
            .particle(Particles.blockCrack(center.state()), 24, 0, 0, 0, 1.2D, 0.1D)
            .sound(Sounds.ENTITY_GENERIC_EXPLODE, 0.7F, 1.4F));
  }

  /** Whether a charge at {@code level} opens a block of {@code type}, with {@code pickaxe} doing the breaking. */
  boolean blastable(Id type, int level, ItemRef pickaxe) {
    return PickaxeBore.STONE.contains(type)
        || PickaxeDeepCore.DEEPSLATE_BLOCKS.contains(type)
        || PickaxeVein.isOre(type)
        || (level >= getConfig().chargeObsidianLevel && PickaxeObsidianRush.isRushTarget(type)
        && PickaxeObsidianRush.isRushPickaxe(pickaxe));
  }

  private void bore(PlayerRef player, BlockRef origin, Id originType, List<BlockRef> targets) {
    if (!PickaxeBore.ready(this, player, origin, originType)) {
      return;
    }

    ItemRef tool = player.inventory().mainHand();
    Vec3 facing = player.location().direction();
    cue(origin.center(), new FxCue(PickaxesDeclarations.CUE_BORE_START, FxArgs.builder().vector("direction", facing)
            .number("radius", 1.4D).flag("quiet", true).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> TradeLooks.fractureRig(this, origin.center().add(facing.multiply(-0.5D)),
            facing.multiply(-1D), 1.4D, originType, 7, 14, FxKind.AESTHETIC, player));
    List<BlockRef> bored = new ArrayList<>(targets.size());
    PickaxeBore.breakTargets(this, player, targets, (Id type) -> boreable(type, tool),
        getConfig().durabilityPerBonusBlock, (BlockRef target, int index) -> {
          bored.add(target);
          cue(target.center(), new FxCue(PickaxesDeclarations.CUE_BORE_CRUMB, FxArgs.builder().id("block", target.type())
                  .vector("direction", facing).build()), FxPriority.TRAIL, FxKind.AESTHETIC, player,
              (FxEmitter fallback) -> fallback.particle(Particles.blockCrack(target.state()), 2, 0, 0, 0, 0.2, 0.0));
        }, (int broken) -> {
          if (broken > 0 && player.isOnline()) {
            xpOnBlocks(player, bored, getConfig().xpPerBlock);
            addStat(player, "pickaxe.earthshaker.blocks-bored", broken);
            cue(player, MutationCue.WORK);
          }
        });
  }

  /**
   * Whether {@code player} breaking {@code origin} sets a bore off: sneaking with the held pickaxe, a block nobody
   * placed and the break rules. The extra blocks of a bore or a vein never bore again, so one swing cannot chain.
   */
  public boolean bores(PlayerRef player, BlockRef origin) {
    ItemRef tool = player.inventory().mainHand();
    return player.isSneaking() && !BonusBreaks.isActive(player) && !VEIN_MINED.get(origin) && ItemKinds.isPickaxe(tool)
        && boreable(origin.type(), tool) && !Mutations.farmed(origin)
        && resolveBlockBreakContext(player, origin.location()) != null;
  }

  static boolean boreable(Id type, ItemRef tool) {
    return PickaxeBore.STONE.contains(type)
        || PickaxeDeepCore.DEEPSLATE_BLOCKS.contains(type)
        || (PickaxeObsidianRush.isRushTarget(type) && PickaxeObsidianRush.isRushPickaxe(tool));
  }

  static double stoneSpeedBonus(float hardness) {
    return Math.max(0D, (hardness / STONE_HARDNESS) - 1D);
  }

  int getChargeRadius(int level) {
    return Math.max(1, getConfig().chargeRadiusBase + level);
  }

  double getSpeedShare(int level) {
    return Math.min(1D, level * getConfig().speedSharePerLevel);
  }

  @ConfigDescription("Mining stone, deepslate or obsidian bores a 3 by 3 face, the harder blocks mine at stone speed, and Prospector's Charges open stone around them.")
  public static class Config extends SkillUpgrade.ToolConfig {
    @ConfigDoc(value = "Share of the gap to stone speed closed per level on deepslate and obsidian.", impact = "Higher values reach full stone speed at lower levels; capped at the full gap.")
    double speedSharePerLevel = 0.34;
    @ConfigDoc(value = "How long the speed lasts after each swing, in ticks.", impact = "Higher values keep the speed between slow swings.")
    int boostDurationTicks = 60;
    @ConfigDoc(value = "Extra pickaxe durability lost per bored block.", impact = "Higher values wear the pickaxe out faster.")
    int durabilityPerBonusBlock = 1;
    @ConfigDoc(value = "Skill XP for each bored block.", impact = "Higher values reward tunnelling.")
    double xpPerBlock = 0.5;
    @ConfigDoc(value = "Charge radius in blocks before adding the level.", impact = "Higher values open larger spheres at every level.")
    int chargeRadiusBase = 1;
    @ConfigDoc(value = "Ticks between pressing a charge and its blast.", impact = "Higher values give more time to step away.")
    int chargeFuseTicks = 60;
    @ConfigDoc(value = "Blocks a blast breaks per tick.", impact = "Higher values open the sphere faster but cost more block updates per tick.")
    int chargeBlocksPerTick = 12;
    @ConfigDoc(value = "How long ores just outside the sphere glow, in ticks.", impact = "Higher values keep the outlines up longer.")
    int chargeGlowTicks = 200;
    @ConfigDoc(value = "Level from which a charge also opens obsidian, with a diamond or netherite pickaxe.", impact = "Lower values let charges open obsidian sooner.")
    int chargeObsidianLevel = 3;
  }
}
