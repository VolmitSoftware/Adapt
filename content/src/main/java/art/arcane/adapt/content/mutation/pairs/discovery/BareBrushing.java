package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryArchaeologist;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.DiscoveryDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Discovery leading Unarmed, third ability: you can brush suspicious sand and gravel with an empty hand, faster than a
 * brush. A block brushed clean this way gives an Archaeologist reward with a better rare chance; the game's own buried
 * item stays sealed, since only a real brush draws it out.
 */
public final class BareBrushing extends PairAbility<BareBrushing.Config> {
  private static final String DUSTED = "dusted";
  private static final int LAST_STAGE = 3;

  private final Cooldowns strokes = cooldowns();

  public BareBrushing(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("suspicious_gravel"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(speed(level), 2) + "x", 1);
    statLore(v, "+" + Format.pc(rareBonus(level), 0), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    BlockRef block = e.clickedBlock();
    if (e.hand() != Hand.MAIN_HAND || e.action() != InteractAction.RIGHT_CLICK_BLOCK || block == null
        || !PairFinds.suspicious(block.type()) || !player.inventory().mainHand().isEmpty() || getActiveLevel(player) <= 0) {
      return;
    }
    long stroke = Math.round(getConfig().strokeMillis / speed(getActiveLevel(player)));
    if (!strokes.isReady(player.uuid(), stroke)) {
      return;
    }
    strokes.mark(player.uuid());
    e.setCancelled(true);
    BlockStateRef state = block.state();
    String stage = state.property(DUSTED);
    int dusted = stage == null ? 0 : Integer.parseInt(stage);
    if (dusted < LAST_STAGE) {
      block.setState(state.with(DUSTED, String.valueOf(dusted + 1)), false);
      cue(block.center(), new FxCue(DiscoveryDeclarations.CUE_BRUSH_STROKE, FxArgs.builder().id("block", block.type())
              .integer("stage", dusted + 1).vector("direction", player.location().direction()).build()), FxPriority.TRAIL,
          FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
              .particle(Particles.blockCrack(state), 4, 0.3D, 0.3D, 0.3D, 0.02D, 0D));
      return;
    }
    boolean farmed = Mutations.farmed(block);
    block.setType(Id.minecraft(block.type().path().replace("suspicious_", "")), false);
    fire(player, null, block.center(), farmed);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    double rare = PairFinds.rareChance(player, getConfig().rareChanceWithoutArchaeologist) + rareBonus(use.level());
    PairFinds.give(player, DiscoveryArchaeologist.rollReward(ThreadLocalRandom.current().nextDouble() < rare), use.center());
    cue(use.center(), new FxCue(Id.adapt("discovery/brushed_find"), FxArgs.EMPTY), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.burst(Particles.WAX_ON, 8, 0.4D));
    return Outcome.INSTANT;
  }

  double speed(int level) {
    return Math.max(0.1D, byLevel(getConfig().speedByLevel, level));
  }

  double rareBonus(int level) {
    return Math.max(0D, byLevel(getConfig().rareBonusByLevel, level));
  }

  @ConfigDescription("Brush suspicious sand and gravel with an empty hand, faster than a brush, for a better rare find.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Brushing speed at levels 1, 2 and 3, against a brush's.", impact = "Higher values brush faster.")
    double[] speedByLevel = {1.75D, 2.25D, 3D};
    @ConfigDoc(value = "Rare find chance added at levels 1, 2 and 3.", impact = "Higher values give rare finds more often.")
    double[] rareBonusByLevel = {0.05D, 0.12D, 0.2D};
    @ConfigDoc(value = "Milliseconds between strokes at brush speed; each stroke dusts one stage.", impact = "Lower values brush faster for everyone.")
    long strokeMillis = 600L;
    @ConfigDoc(value = "Rare find chance used when you have not learned Archaeologist.", impact = "Higher values give rare finds more often.")
    double rareChanceWithoutArchaeologist = 0.04D;
  }
}
