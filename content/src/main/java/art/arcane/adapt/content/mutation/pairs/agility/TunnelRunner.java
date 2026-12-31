package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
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
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BlockFlag;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

/**
 * Agility leading Pickaxe, third ability: each natural rock block you swing at holds Slipstream's run for a few
 * seconds as if you still sprinted, and while it is held your block break speed rises by a share of the run bonus.
 */
public final class TunnelRunner extends PairAbility<TunnelRunner.Config> {
  private static final Id CUE = Id.adapt("agility/tunnel_runner");
  private static final String SLOT = "tunnel_runner";

  public TunnelRunner(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("deepslate"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().breakShareByLevel, level), 0), 1);
    statLore(v, Format.duration(getConfig().holdMillis, 0), 2);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    BlockRef block = e.block();
    int level = getActiveLevel(player);
    if (level <= 0 || !ItemKinds.isPickaxe(player.inventory().mainHand()) || BonusBreaks.isActive(player)
        || BlockFlag.VEIN_MINED.get(block) || !PickRock.natural(block)) {
      return;
    }
    fire(player, null, block.location(), false, block);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    BlockRef block = context(BlockRef.class);
    Slipstream stream = AgilityMoves.slipstream();
    if (block == null || stream == null) {
      return Outcome.MISSED;
    }
    int level = use.level();
    stream.holdRun(player.uuid(), System.currentTimeMillis() + getConfig().holdMillis);
    double bonus = AgilityMoves.runBonus(player);
    double speed = byLevel(getConfig().breakShareByLevel, level) * bonus;
    if (speed > 0D && player.hasAttribute(Attributes.BLOCK_BREAK_SPEED)) {
      AdaptAttributeService.get().applyTimed(player, getId().toString(), SLOT, Attributes.BLOCK_BREAK_SPEED, speed,
          AttributeOperation.ADD_MULTIPLIED_TOTAL, (int) (getConfig().holdMillis / 50L));
    }
    addStat(player, "agility.tunnel-runner.blocks-held", 1);
    cue(block.center(), new FxCue(CUE, AgilityMoves.args(this).id("block", block.type()).number("bonus", bonus)
        .number("share", AgilityMoves.runProgress(player)).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx
        .particle(Particles.blockCrack(block.state()), 6, 0D, 0.3D, 0D, 0.3D, 0.05D)
        .sound(Sounds.BLOCK_DEEPSLATE_BREAK, 0.5F, 1.1F));
    return Outcome.QUIET;
  }

  @ConfigDescription("Mining natural rock keeps your Slipstream run going and turns it into dig speed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of your run bonus added to block break speed at levels 1, 2 and 3.", impact = "Higher values dig faster at speed.")
    double[] breakShareByLevel = {0.5D, 0.75D, 1.0D};
    @ConfigDoc(value = "How long each natural block holds the run and the dig speed, in milliseconds.", impact = "Higher values forgive longer pauses between blocks.")
    long holdMillis = 3_000L;
  }
}
