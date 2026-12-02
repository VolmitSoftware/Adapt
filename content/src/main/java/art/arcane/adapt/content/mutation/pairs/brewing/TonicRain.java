package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.world.TimePort;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowables;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowthPulses;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.List;

/** Brewing leading Herbalism, second ability: your Healing or Regeneration splash grows the crops it lands on. */
public final class TonicRain extends PairAbility<TonicRain.Config> {
  private static final double GROWTH_FACTOR = 12.0D;
  private static final int GROWTH_TICKS = 40;
  private static final List<Id> TONICS = List.of(Brews.INSTANT_HEALTH, Brews.REGENERATION);
  private static final int REACH = 4;
  private static final int DEPTH = 2;

  public TonicRain(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("wheat"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().stagesByLevel, level)), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PotionSplashEvent e) {
    PlayerRef thrower = e.isCancelled() ? null : Brews.brewerThrew(e.potion(), e.item());
    if (thrower != null && getActiveLevel(thrower) > 0 && Brews.carries(e.effects(), TONICS)) {
      fire(thrower, null, e.potion().location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PotionSplashEvent e = context(PotionSplashEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    Loc at = e.potion().location();
    int stages = byLevel(getConfig().stagesByLevel, use.level());
    BlockRef center = at.world().blockAt(at);
    int grown = 0;
    for (int dx = -REACH; dx <= REACH; dx++) {
      for (int dz = -REACH; dz <= REACH; dz++) {
        if ((dx * dx) + (dz * dz) > REACH * REACH) {
          continue;
        }
        for (int dy = -DEPTH; dy <= DEPTH; dy++) {
          BlockRef block = center.relative(dx, dy, dz);
          if (grow(use.player(), block, stages)) {
            grown++;
          }
        }
      }
    }
    return grown > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  private boolean grow(PlayerRef player, BlockRef block, int stages) {
    BlockStateRef state = block.state();
    if (!HerbalismGrowables.isCrop(block.type()) || state.age() < 0 || state.age() >= state.maxAge()
        || !HerbalismGrowthPulses.mayGrow(this, player, block)) {
      return false;
    }
    TimePort time = TimePort.current();
    if (time.blocksAvailable() && time.accelerate(block, 1.0D + stages * GROWTH_FACTOR, GROWTH_TICKS)) {
      cue(block.center(), FxCue.of(BrewingDeclarations.Cues.GROWTH_PULSE), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
          (FxEmitter fallback) -> {
          });
      return true;
    }
    int age = Math.min(state.maxAge(), state.age() + stages);
    block.setState(state.with("age", Integer.toString(age)), true);
    fx(block.center(), FxPriority.AMBIENT, FxKind.AESTHETIC, player)
        .particle(Particles.HAPPY_VILLAGER, 3, 0.3D, 0.3D, 0.3D, 0D, 0D);
    return true;
  }

  @ConfigDescription("Your Healing or Regeneration splash grows every crop it lands on.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Growth stages each crop gains at levels 1, 2 and 3.", impact = "Higher values ripen crops faster.")
    int[] stagesByLevel = {1, 2, 3};
  }
}
