package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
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
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.content.adaptation.axe.AxeFelling;
import art.arcane.adapt.content.adaptation.axe.upgraded.Timberfall;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.axes.AxesKit;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;

/**
 * Pickaxes leading Axes, second ability: cutting the foot of a free-standing natural rock column with a pickaxe topples
 * the whole column away from you like a felled trunk. Every block is mined into your pack with the held pickaxe, and the
 * mobs in the strip it falls across are crushed, knocked flat and sundered.
 */
public final class PillarFell extends PairAbility<PillarFell.Config> {
  public PillarFell(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("pointed_dripstone"));
    requires(Timberfall.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().maxBlocksByLevel, level), 1);
    statLore(v, byLevel(getConfig().damageCapByLevel, level), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (e.protectionProbe() || getActiveLevel(player) <= 0 || !PillarColumn.ROCK.contains(e.block().type())
        || !ItemKinds.isPickaxe(player.inventory().mainHand()) || !PickaxeSignals.ownNaturalBreak(e)) {
      return;
    }
    fire(player, null, e.block().location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockBreakEvent event = context(BlockBreakEvent.class);
    if (event == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Config config = getConfig();
    int level = use.level();
    BlockRef foot = event.block();
    PillarColumn column = PillarColumn.scan(foot, byLevel(config.maxBlocksByLevel, level), config.minHeight,
        config.maxWidth);
    if (column == null) {
      return Outcome.MISSED;
    }
    Loc pivot = new Loc(foot.world(), foot.x() + 0.5D, foot.y(), foot.z() + 0.5D);
    Vec3 away = away(player, pivot);
    if (!mayFell(player, column, pivot, away)) {
      return Outcome.MISSED;
    }
    AxeFelling.fall(player, pivot, column.cells());
    int felled = 1 + mine(player, column, foot);
    HudStatus.cooldown(player, this, cooldownMillis(level));
    double length = column.layers();
    double width = column.width();
    cue(pivot, new FxCue(PickaxesDeclarations.CUE_PILLAR_FELL, FxArgs.builder().vector("away", away)
            .number("length", length).number("width", width).integer("ticks", config.toppleTicks)
            .integer("blocks", felled).id("block", foot.type()).build()), FxPriority.TRANSITION, FxKind.AESTHETIC,
        player, (FxEmitter fallback) -> fallback
            .particle(Particles.blockCrack(foot.state()), 12, 0, 0.5D, 0, 0.4D, 0.05D)
            .sound(Sounds.BLOCK_STONE_BREAK, 0.8F, 0.8F));
    double damage = Math.min(byLevel(config.damageCapByLevel, level), felled * config.damagePerBlock);
    int sunder = byLevel(config.sunderByLevel, level);
    AdaptApi.scheduler().runEntity(player, () -> crush(player, pivot, away, length, width, damage, sunder),
        config.toppleTicks);
    return Outcome.QUIET;
  }

  /** The way the column falls: away from the player along the ground, their facing when they stand on it. */
  private static Vec3 away(PlayerRef player, Loc pivot) {
    Vec3 flat = pivot.position().subtract(player.location().position()).withY(0D);
    if (flat.lengthSquared() < 1.0E-6D) {
      flat = player.location().direction().withY(0D);
    }
    return flat.lengthSquared() < 1.0E-6D ? new Vec3(0D, 0D, 1D) : flat.normalize();
  }

  /** Every cell and the ground the column lands on must be land the player may break in. */
  private boolean mayFell(PlayerRef player, PillarColumn column, Loc pivot, Vec3 away) {
    for (BlockRef cell : column.cells()) {
      if (!canBlockBreak(player, cell.location())) {
        return false;
      }
    }
    for (int step = 1; step <= column.layers(); step += getConfig().landingSample) {
      Vec3 at = pivot.position().add(away.multiply(step));
      if (!canBlockBreak(player, Loc.of(pivot.world(), at))) {
        return false;
      }
    }
    return true;
  }

  /** Mines every cell but the foot, which the swing is already breaking, into the pack; the blocks mined. */
  private int mine(PlayerRef player, PillarColumn column, BlockRef foot) {
    ItemRef pick = player.inventory().mainHand();
    int mined = 0;
    for (BlockRef cell : new ArrayList<>(column.cells())) {
      if (cell.equals(foot) || cell.isAir()) {
        continue;
      }
      if (!BonusBreaks.canCharge(pick, getConfig().durabilityPerBlock)) {
        break;
      }
      if (BonusBreaks.breakBlockWith(player, cell, pick, getConfig().durabilityPerBlock, BonusBreaks.Drops.INVENTORY)) {
        mined++;
      }
    }
    return mined;
  }

  /** The column lands: everything in the strip it fell across takes the crush, and is thrown flat. */
  private void crush(PlayerRef player, Loc pivot, Vec3 away, double length, double width, double damage, int sunder) {
    if (!player.isOnline() || damage <= 0D) {
      return;
    }
    Config config = getConfig();
    Vec3 base = pivot.position();
    Vec3 side = new Vec3(-away.z(), 0D, away.x());
    Loc middle = Loc.of(pivot.world(), base.add(away.multiply(length / 2D)));
    for (LivingRef target : AxesKit.around(player, middle, length / 2D + width + 1D)) {
      Vec3 offset = target.location().position().subtract(base);
      double along = offset.dot(away);
      if (along < -0.5D || along > length + 0.5D || Math.abs(offset.dot(side)) > width / 2D + config.stripMargin
          || offset.y() < -1D || offset.y() > width + config.stripHeight || !TargetRules.harmable(this, player, target)) {
        continue;
      }
      boolean person = target instanceof PlayerRef;
      double dealt = person ? damage * config.playerShare : damage;
      AdaptApi.scheduler().runEntity(target, () -> {
        AbilityDamage.deal(target, dealt, player);
        target.setVelocity(away.multiply(config.pushStrength).withY(config.pushLift));
        if (!person && sunder > 0) {
          PickaxeAxesKit.shred(player, target, sunder);
        }
        fx(target.location(), FxPriority.COMBAT, FxKind.AESTHETIC, player)
            .sound(Sounds.ENTITY_PLAYER_ATTACK_KNOCKBACK, 0.7F, 0.9F);
      });
    }
  }

  @ConfigDescription("Cut the foot of a natural rock pillar with a pickaxe and the whole column topples away from you, mined into your pack, crushing and sundering what it lands on.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most blocks of one column that fall, at levels 1, 2 and 3.", impact = "Higher values fell taller or thicker pillars whole.")
    int[] maxBlocksByLevel = {16, 32, 48};
    @ConfigDoc(value = "Most crush damage a fall deals to one creature, at levels 1, 2 and 3.", impact = "Higher values hurt what the pillar lands on more.")
    double[] damageCapByLevel = {8D, 12D, 16D};
    @ConfigDoc(value = "Sunder layers each creature in the strip gains, at levels 1, 2 and 3.", impact = "Higher values strip more armor.")
    int[] sunderByLevel = {0, 1, 2};
    @ConfigDoc(value = "Crush damage for each felled block, before the cap.", impact = "Higher values make thin pillars hit harder.")
    double damagePerBlock = 1D;
    @ConfigDoc(value = "Share of the crush damage a player in the strip takes.", impact = "Higher values hurt players more where PvP is allowed.")
    double playerShare = 0.5D;
    @ConfigDoc(value = "Fewest layers a column must have to fall.", impact = "Higher values leave short stumps standing.")
    int minHeight = 4;
    @ConfigDoc(value = "Most blocks across, along either axis, a column may be.", impact = "Higher values fell wider pillars.")
    int maxWidth = 3;
    @ConfigDoc(value = "Durability the pickaxe loses for each felled block.", impact = "Higher values wear the pickaxe faster.")
    int durabilityPerBlock = 1;
    @ConfigDoc(value = "Ticks the column takes to tip over before it lands.", impact = "Higher values give more time to step out of the strip.")
    int toppleTicks = 8;
    @ConfigDoc(value = "Blocks along the landing strip between protection checks.", impact = "Lower values check the strip more closely.")
    int landingSample = 2;
    @ConfigDoc(value = "Blocks beside the column's width that still count as in the strip.", impact = "Higher values catch creatures at the edges.")
    double stripMargin = 0.6D;
    @ConfigDoc(value = "Blocks above the column's width that still count as in the strip.", impact = "Higher values catch taller creatures.")
    double stripHeight = 1.5D;
    @ConfigDoc(value = "Horizontal push, away from you, on what the column lands on.", impact = "Higher values throw creatures farther.")
    double pushStrength = 0.9D;
    @ConfigDoc(value = "Upward push on what the column lands on.", impact = "Higher values lift creatures more; low values knock them flat.")
    double pushLift = 0.15D;

    public Config() {
      cooldownMillisByLevel = new long[]{6_000L, 5_000L, 4_000L};
    }
  }
}
