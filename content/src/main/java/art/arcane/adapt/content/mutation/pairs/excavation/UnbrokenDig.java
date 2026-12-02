package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationBlocks;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Excavation leading Chronos, third ability: Hasty Excavator's speed keeps building while you dig without a pause,
 * the way Overtime stretches an effect. Each block in a row adds break speed up to a cap; a short pause resets it.
 */
public final class UnbrokenDig extends PairAbility<UnbrokenDig.Config> {
  private static final Id MODIFIER = Id.adapt("excavation-unbroken-dig");
  private final Map<UUID, Streak> streaks = new ConcurrentHashMap<>();

  private record Streak(int blocks, long last, long dig) {
  }

  public UnbrokenDig(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("golden_shovel"));
    needs(PlatformNeed.attribute(Attributes.BLOCK_BREAK_SPEED));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(getConfig().speedPerBlock, 2), 1);
    statLore(v, Format.f(byLevel(getConfig().maxSpeedByLevel, level), 2), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (!e.protectionProbe() && ItemKinds.isShovel(player.inventory().mainHand())
        && ExcavationBlocks.isShovelable(e.block().type()) && getActiveLevel(player) > 0) {
      fire(player, null, e.block().location(), false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    streaks.remove(e.player().uuid());
    e.player().removeModifier(Attributes.BLOCK_BREAK_SPEED, MODIFIER);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    long now = System.currentTimeMillis();
    Streak streak = streaks.get(player.uuid());
    int blocks = streak != null && now - streak.last() <= getConfig().pauseMillis ? streak.blocks() + 1 : 1;
    long dig = streak == null ? 0L : streak.dig() + 1L;
    streaks.put(player.uuid(), new Streak(blocks, now, dig));
    double cap = byLevel(getConfig().maxSpeedByLevel, use.level());
    double bonus = Math.min(cap, (blocks - 1) * getConfig().speedPerBlock);
    double before = Math.min(cap, (blocks - 2) * getConfig().speedPerBlock);
    if (bonus <= 0D) {
      player.removeModifier(Attributes.BLOCK_BREAK_SPEED, MODIFIER);
      return Outcome.MISSED;
    }
    player.setTransientModifier(Attributes.BLOCK_BREAK_SPEED,
        new AttributeMod(MODIFIER, bonus, AttributeOperation.ADD_VALUE));
    boolean meter = ExcavationFidelity.screens(player);
    if (meter) {
      showChain(player, now, bonus, cap);
    }
    AdaptApi.scheduler().runEntity(player, () -> {
      Streak last = streaks.get(player.uuid());
      if (last == null || last.dig() == dig) {
        streaks.remove(player.uuid());
        player.removeModifier(Attributes.BLOCK_BREAK_SPEED, MODIFIER);
        if (meter) {
          HudStatus.clear(player.uuid(), this, HudGlyph.DURATION);
        }
      }
    }, (getConfig().pauseMillis / 50L) + 1L);
    return bonus > before ? Outcome.INSTANT : Outcome.MISSED;
  }

  /** The chain meter: one notch per step of speed, draining over the pause window, with a chime that climbs. */
  private void showChain(PlayerRef player, long now, double bonus, double cap) {
    double step = Math.max(0.0001D, getConfig().speedPerBlock);
    int notches = (int) Math.max(1L, Math.round(cap / step));
    int lit = (int) Math.min(notches, Math.round(bonus / step));
    HudStatus.duration(player.uuid(), this, now, getConfig().pauseMillis, lit, notches);
    double pitch = 0.8D + 1.0D * Math.min(1D, bonus / Math.max(step, cap));
    ExcavationFidelity.cue(this, player, "unbroken_chime", FxArgs.builder().number("pitch", pitch).build(),
        FxPriority.AMBIENT, FxKind.AESTHETIC, player, (FxEmitter ignored) -> {
        });
  }

  @ConfigDescription("Digging without a pause keeps adding break speed up to a cap.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Break speed added per block dug in a row.", impact = "Higher values build speed faster.")
    double speedPerBlock = 0.05D;
    @ConfigDoc(value = "Most break speed the streak adds at levels 1, 2 and 3.", impact = "Higher values let long digs get faster.")
    double[] maxSpeedByLevel = {0.2D, 0.3D, 0.4D};
    @ConfigDoc(value = "Milliseconds without a dig that end the streak.", impact = "Higher values forgive longer pauses.")
    long pauseMillis = 2000L;
  }
}
