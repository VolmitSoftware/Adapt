/*------------------------------------------------------------------------------
 -   Adapt is a Skill/Integration plugin  for Minecraft Bukkit Servers
 -   Copyright (c) 2022 Arcane Arts (Volmit Software)
 -
 -   This program is free software: you can redistribute it and/or modify
 -   it under the terms of the GNU General Public License as published by
 -   the Free Software Foundation, either version 3 of the License, or
 -   (at your option) any later version.
 -
 -   This program is distributed in the hope that it will be useful,
 -   but WITHOUT ANY WARRANTY; without even the implied warranty of
 -   MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 -   GNU General Public License for more details.
 -
 -   You should have received a copy of the GNU General Public License
 -   along with this program.  If not, see <https://www.gnu.org/licenses/>.
 -----------------------------------------------------------------------------*/

package art.arcane.adapt.content.adaptation.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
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
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.ViewerDisplayPort;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.fx.TradeLooks;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import org.jetbrains.annotations.Nullable;

import java.util.List;

import java.util.concurrent.ThreadLocalRandom;
public class PickaxeChisel extends SimpleAdaptation<PickaxeChisel.Config> {
  private static final Rgb SEAL = new Rgb(214, 196, 255);
  public static final Id ID = Id.adapt("pickaxe/chisel");
  private static final DataKey<Byte> CHIPPED = DataKey.adapt("ore_chipped", DataCodecs.BYTE);
  private static final Id SILK_TOUCH = Id.minecraft("silk_touch");
  private static final Id MENDING = Id.minecraft("mending");
  private static final String VEIN_COUNT = "adapt.mutated.signature.pickaxe.discovery.third.count";

  public PickaxeChisel() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("iron_nugget"));
    setInterval(7433);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("iron_pickaxe"))
        .key("challenge_pickaxe_chisel_500")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_pickaxe_chisel_500", "pickaxe.chisel.extra-ores", 500, 400);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, PickaxePreferences.REQUIRE_SNEAK, PickaxePreferences.RESERVE);
  }

  @Override
  public boolean scalesPastMaxLevel() {
    return false;
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.pc(getDropChance(getLevelPercent(level)), 0), 1);
    statLore(v, TextFormat.RED, "- ", getDamagePerBlock(getLevelPercent(level)), 2);
  }

  private int getCooldownTime(double levelPercent) {
    return getConfig().cooldownTime;
  }

  private double getDropChance(double levelPercent) {
    return ((levelPercent) * getConfig().dropChanceFactor) + getConfig().dropChanceBase;
  }

  private double getBreakChance(double levelPercent) {
    return getConfig().breakChance;
  }

  private int getDamagePerBlock(double levelPercent) {
    return (int) (getConfig().damagePerBlockBase + (getConfig().damageFactorInverseMultiplier * ((1D - levelPercent))));
  }

  private boolean ready(PlayerRef p) {
    if (!ItemKinds.isPickaxe(p.inventory().mainHand()) || !hasActiveAdaptation(p)
        || !preference(p, PickaxePreferences.RESERVE).permits(p.inventory().mainHand(), getDamagePerBlock(getLearnedLevelPercent(p)))) {
      return false;
    }
    ItemRef hand = p.inventory().mainHand();
    return chiselTool(hand) && p.cooldownTicks(hand.type()) <= 0;
  }

  /** Ore Chisel's tool rule, shared by every chisel variant: Silk Touch and Mending tools cannot chisel. */
  public static boolean chiselTool(ItemRef tool) {
    return !tool.enchantments().containsKey(SILK_TOUCH) && !tool.enchantments().containsKey(MENDING);
  }

  /**
   * Whether a chisel variant may work {@code ore} with {@code tool}: Ore Chisel is registered and enabled, the tool
   * passes its rule and no protection plugin vetoes breaking the ore.
   */
  public static boolean admits(PlayerRef p, BlockRef ore, ItemRef tool) {
    return shared() != null && p.gameMode().isSurvivalLike() && chiselTool(tool) && unspent(ore)
        && ProtectionProbes.attemptBlockBreakProbe(p, ore);
  }

  private static boolean unspent(BlockRef ore) {
    return ItemKinds.isOre(ore.state()) && !ore.data().has(CHIPPED) && !XpProvenance.wasPlaced(ore)
        && !Mutations.farmed(ore);
  }

  /**
   * All chisel variants share one bonus per natural ore. Claim it on the block's owning thread before spawning
   * anything or starting a delivery. Misses can be retried, and ordinary mining still gets its normal yield.
   */
  public static boolean claimChip(BlockRef ore, double chance) {
    if (!(ThreadLocalRandom.current().nextDouble() < chance) || !unspent(ore)) {
      return false;
    }
    ore.data().set(CHIPPED, (byte) 1);
    return ore.data().has(CHIPPED);
  }

  /**
   * Ore Chisel's wear on the ore after a chisel variant worked it: rolls the same break chance and cracks the ore
   * with {@code tool}. True when the ore cracked.
   */
  public static boolean crack(PlayerRef p, BlockRef ore, ItemRef tool) {
    PickaxeChisel chisel = shared();
    return chisel != null && chisel.rollCrack(p, ore, ore.center(), tool);
  }

  private static @Nullable PickaxeChisel shared() {
    return AdaptApi.content().adaptation(ID).filter(PickaxeChisel.class::isInstance).map(PickaxeChisel.class::cast)
        .filter(PickaxeChisel::isEnabled).orElse(null);
  }

  private boolean rollCrack(PlayerRef p, BlockRef target, Loc c, ItemRef tool) {
    BlockStateRef b = target.state();
    if (!ItemKinds.isOre(b) || ThreadLocalRandom.current().nextDouble() >= getBreakChance(getLevelPercent(getActiveLevel(p)))) {
      return false;
    }
    cue(c, new FxCue(PickaxesDeclarations.CUE_CHISEL_SHATTER, FxArgs.builder().id("block", b.type())
            .vector("direction", p.location().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, p,
        (FxEmitter fallback) -> {
          TradeLooks.fractureRig(this, c, p.location().direction().multiply(-1D), 0.7D, b.type(), 5, 12,
              FxKind.AESTHETIC, p);
          fallback.particle(Particles.blockCrack(b), 8, 0, 0, 0, 0.12, 0.05)
              .chord(Sounds.BLOCK_BASALT_BREAK, 1.25f, 0.4f, Sounds.BLOCK_DEEPSLATE_PLACE, 1.25f, 0.887f);
        });
    boolean broken = target.breakNaturally(tool);
    // A direct break bypasses the platform's normal block-data cleanup.
    if (!target.type().equals(b.type())) {
      target.data().remove(CHIPPED);
    }
    return broken;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    InteractAction action = e.action();
    if (action != InteractAction.RIGHT_CLICK_BLOCK && action != InteractAction.RIGHT_CLICK_AIR) {
      return;
    }

    if (e.hand() != null && e.hand() != Hand.MAIN_HAND) {
      return;
    }
    if ((action == InteractAction.RIGHT_CLICK_BLOCK && e.useBlock() == UseResult.DENY)
        || (action == InteractAction.RIGHT_CLICK_AIR && e.useItem() == UseResult.DENY)) {
      return;
    }

    PlayerRef p = e.player();
    if ((preference(p, PickaxePreferences.REQUIRE_SNEAK) == CommonPreferences.Toggle.ON && !p.isSneaking()) || !ready(p)) {
      return;
    }
    if (action == InteractAction.RIGHT_CLICK_AIR && AdaptApi.scheduler().isRegionized()) {
      return;
    }

    BlockRef target = action == InteractAction.RIGHT_CLICK_BLOCK ? e.clickedBlock() : p.targetBlock(5);
    if (target == null) {
      return;
    }
    chisel(p, target);
  }

  private void chisel(PlayerRef p, BlockRef target) {
    ItemRef hand = p.inventory().mainHand();
    if (AdaptApi.scheduler().isRegionized()
        && (!AdaptApi.scheduler().owns(p) || !AdaptApi.scheduler().owns(target.location()))) {
      return;
    }

    if (!canBlockBreak(p, target.location())) {
      return;
    }
    BlockStateRef b = target.state();
    if (ItemKinds.isOre(b)) {
      ItemRef is = getDropFor(b.type());
      if (is == null) {
        return;
      }
      if (!admits(p, target, hand) || !target.type().equals(b.type())) {
        return;
      }

      Vec3 hit = AdaptApi.scheduler().isRegionized() ? null : rayHit(p, 8);
      Loc c = hit != null ? Loc.of(p.world(), hit) : target.center();

      cue(c, new FxCue(PickaxesDeclarations.CUE_CHISEL, FxArgs.builder().id("block", b.type())
              .vector("toward", p.eyeLocation().position()).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, p,
          (FxEmitter fallback) -> fallback
              .particle(Particles.CRIT, 6, 0, 0, 0, 0.08, 0.1)
              .particle(Particles.ELECTRIC_SPARK, 4, 0, 0, 0, 0.06, 0.05)
              .chord(Sounds.BLOCK_DEEPSLATE_PLACE, 1.25f, 1.4f, Sounds.BLOCK_METAL_HIT, 1.25f, 1.7f, Sounds.BLOCK_STONE_HIT, 0.6f, 1.9f));

      int cooldownTicks = getCooldownTime(getLearnedLevelPercent(p));
      p.setCooldown(hand.type(), cooldownTicks);
      HudStatus.cooldown(p, this, cooldownTicks * 50L);
      damageHand(p, getDamagePerBlock(getLearnedLevelPercent(p)));

      if (claimChip(target, getDropChance(getLevelPercent(getActiveLevel(p))))) {
        cue(c, new FxCue(PickaxesDeclarations.CUE_CHISEL_POP, FxArgs.builder().id("block", b.type())
                .vector("toward", p.eyeLocation().position()).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, p,
            (FxEmitter fallback) -> fallback
            .particle(Particles.itemCrack(is), 4, 0, 0, 0, 0.08, 0.1)
            .chord(Sounds.BLOCK_DEEPSLATE_PLACE, 1.25f, 0.787f, Sounds.BLOCK_AMETHYST_BLOCK_PLACE, 0.55f, 1.89f));
        FxAttach seal = Fx.attach(this, p, new FxCue(PickaxesDeclarations.CUE_CHISEL_SEAL, FxArgs.builder()
            .vector("at", c.position()).build()), FxKind.AESTHETIC, p);
        if (seal.active()) {
          AdaptApi.scheduler().runEntity(p, seal::end, 6L);
        } else {
          TradeLooks.frameUncued(this, c, p.location().direction().multiply(-1D), TradeLooks.Frame.GEM, 0.6D, 0.12D, 0D, 8,
              SEAL, FxKind.AESTHETIC, p);
          timeline(c, FxKind.AESTHETIC, p)
              .duration(6)
              .priority(FxPriority.TRANSITION)
              .frame((fxE, tick, progress) -> {
                if (tick == 0 || tick == 3 || tick == 5) {
                  fxE.sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.35F, (float) (1.2D + (progress * 0.7D)));
                }
              })
              .start();
        }
        target.world().dropItemNaturally(c.position().subtract(p.location().direction().multiply(0.1)), is);
        addStat(p, "pickaxe.chisel.extra-ores", 1);
      } else {
        cue(c, new FxCue(PickaxesDeclarations.CUE_CHISEL_SCUFF, FxArgs.builder().id("block", b.type())
                .vector("direction", p.location().direction()).build()), FxPriority.TRANSITION, FxKind.AESTHETIC, p,
            (FxEmitter fallback) -> fallback
            .particle(Particles.itemCrack(is), 3, 0, 0, 0, 0.02, 0.1)
            .particle(Particles.blockCrack(b), 3, 0, 0, 0, 0.1, 0.0)
            .particle(Particles.SMOKE, 2, 0, 0.1, 0, 0.05, 0.01));
      }

      if (masterworked(p)) {
        readVein(p, target);
      }
      rollCrack(p, target, c, p.inventory().mainHand());
    }
  }

  /** Lights the rest of {@code ore}'s vein for {@code p} and shows its size on the action bar. */
  private void readVein(PlayerRef p, BlockRef ore) {
    List<BlockRef> vein = PickaxeVein.siblings(this, p, ore, getConfig().masterworkVeinRadius,
        getConfig().masterworkVeinMaxBlocks + 1);
    for (BlockRef block : vein) {
      PickaxeQuarrySense.showOre(this, p, block.location(), block.type(), PickaxeQuarrySense.oreColor(block.type()),
          getConfig().masterworkVeinGlowTicks);
    }
    HudStatus.show(p, Text.key(VEIN_COUNT).with("count", vein.size() + 1).resolve(p));
  }

  /** Clears the glow a vein read left on an ore the reader then broke. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    BlockRef block = e.block();
    if (e.protectionProbe() || !masterworked(e.player()) || !PickaxeVein.isOre(block.type())) {
      return;
    }
    String key = "ore-" + block.x() + ":" + block.y() + ":" + block.z();
    MarkPort.current().clearViewerKey(getId().toString(), key, e.player().uuid());
    ViewerDisplayPort.current().clearViewerKey(getId().toString(), key, e.player().uuid());
  }

  static Vec3 rayHit(PlayerRef player, double range) {
    Loc eye = player.eyeLocation();
    Vec3 start = eye.position();
    Vec3 direction = eye.direction();
    BlockRef hit = player.world().rayTraceBlock(start, direction, range, false);
    if (hit == null) {
      return null;
    }
    List<Box> boxes = hit.collisionBoxes();
    if (boxes.isEmpty()) {
      boxes = List.of(new Box(hit.x(), hit.y(), hit.z(), hit.x() + 1D, hit.y() + 1D, hit.z() + 1D));
    }
    double nearest = Double.POSITIVE_INFINITY;
    for (Box box : boxes) {
      double entry = entryDistance(start, direction, box);
      if (entry >= 0D && entry <= range && entry < nearest) {
        nearest = entry;
      }
    }
    return Double.isInfinite(nearest) ? null : start.add(direction.multiply(nearest));
  }

  static double entryDistance(Vec3 start, Vec3 direction, Box box) {
    double near = 0D;
    double far = Double.POSITIVE_INFINITY;
    double[] origin = {start.x(), start.y(), start.z()};
    double[] step = {direction.x(), direction.y(), direction.z()};
    double[] min = {box.minX(), box.minY(), box.minZ()};
    double[] max = {box.maxX(), box.maxY(), box.maxZ()};
    for (int axis = 0; axis < 3; axis++) {
      if (Math.abs(step[axis]) < 1.0E-9D) {
        if (origin[axis] < min[axis] || origin[axis] > max[axis]) {
          return -1D;
        }
        continue;
      }
      double first = (min[axis] - origin[axis]) / step[axis];
      double second = (max[axis] - origin[axis]) / step[axis];
      near = Math.max(near, Math.min(first, second));
      far = Math.min(far, Math.max(first, second));
      if (near > far) {
        return -1D;
      }
    }
    return near;
  }

  public static ItemRef getDropFor(Id type) {
    if (!type.isMinecraft()) {
      return null;
    }
    String drop = switch (type.path()) {
      case "coal_ore", "deepslate_coal_ore" -> "coal";
      case "copper_ore", "deepslate_copper_ore" -> "raw_copper";
      case "gold_ore", "deepslate_gold_ore", "nether_gold_ore" -> "raw_gold";
      case "iron_ore", "deepslate_iron_ore" -> "raw_iron";
      case "diamond_ore", "deepslate_diamond_ore" -> "diamond";
      case "lapis_ore", "deepslate_lapis_ore" -> "lapis_lazuli";
      case "emerald_ore", "deepslate_emerald_ore" -> "emerald";
      case "nether_quartz_ore" -> "quartz";
      case "redstone_ore", "deepslate_redstone_ore" -> "redstone";
      default -> null;
    };
    return drop == null ? null : AdaptApi.platform().host().items().create(Id.minecraft(drop));
  }

  @ConfigDescription("Right-click natural ore to chisel one bonus drop per block at a heavy durability cost.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Cooldown Time for the Pickaxe Chisel adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int cooldownTime = 5;
    @ConfigDoc(value = "Controls Drop Chance Base for the Pickaxe Chisel adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double dropChanceBase = 0.07;
    @ConfigDoc(value = "Controls Drop Chance Factor for the Pickaxe Chisel adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double dropChanceFactor = 0.22;
    @ConfigDoc(value = "Controls Break Chance for the Pickaxe Chisel adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double breakChance = 0.25;
    @ConfigDoc(value = "Controls Damage Per Block Base for the Pickaxe Chisel adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double damagePerBlockBase = 1;
    @ConfigDoc(value = "Controls Damage Factor Inverse Multiplier for the Pickaxe Chisel adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double damageFactorInverseMultiplier = 2;
    @ConfigDoc(value = "Ticks the rest of a vein glows after a masterworked chisel tap reads it.", impact = "Higher values keep the vein lit longer.")
    int masterworkVeinGlowTicks = 300;
    @ConfigDoc(value = "Most vein blocks a masterworked chisel tap reads, not counting the tapped ore.", impact = "Higher values read bigger veins at a higher block-read cost.")
    int masterworkVeinMaxBlocks = 32;
    @ConfigDoc(value = "Farthest a read vein block may be from the tapped ore, in blocks.", impact = "Higher values follow long veins farther.")
    int masterworkVeinRadius = 8;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      maxLevel = 7;
      initialCost = 2;
    }
  }
}
