package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.content.adaptation.excavation.ExcavationBlocks;
import art.arcane.adapt.content.adaptation.excavation.ExcavationPlane;
import art.arcane.adapt.content.adaptation.excavation.ExcavationTunneler;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Brewing leading Excavation, third ability: drinking your own Haste brew with a shovel in hand makes every dig carve
 * Tunneler's plane while it lasts, sneaking or not.
 */
public final class DiggersDraught extends PairAbility<DiggersDraught.Config> {
  private static final Id HASTE = Id.minecraft("haste");
  private final Map<UUID, Long> until = new ConcurrentHashMap<>();
  private final ExcavationPlane plane = new ExcavationPlane(this, (PlayerRef player, List<BlockRef> carved) -> {
  });

  public DiggersDraught(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_shovel"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().longestMillisByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || getActiveLevel(player) <= 0 || !ItemKinds.isShovel(player.inventory().mainHand())
        || !Brews.brewedBy(e.item(), player) || !Brews.carries(Brews.effects(e.item()), List.of(HASTE))) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    Long end = until.isEmpty() ? null : until.get(player.uuid());
    if (end == null || e.isCancelled() || BonusBreaks.isActive(player)) {
      return;
    }
    if (end < System.currentTimeMillis()) {
      until.remove(player.uuid(), end);
      return;
    }
    if (player.isSneaking() || !ItemKinds.isShovel(player.inventory().mainHand())
        || !ExcavationBlocks.isShovelable(e.block().type())) {
      return;
    }
    plane.carve(player, e.block(), bonusBlocks(player), getConfig().durabilityPerBlock, (Id type) -> true);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    until.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerItemConsumeEvent e = context(PlayerItemConsumeEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    long millis = byLevel(getConfig().longestMillisByLevel, use.level());
    for (EffectInstance effect : Brews.effects(e.item())) {
      if (HASTE.equals(effect.type()) && !effect.isInfinite()) {
        millis = Math.min(millis, effect.durationTicks() * 50L);
      }
    }
    long now = System.currentTimeMillis();
    until.put(use.player().uuid(), now + millis);
    HudStatus.duration(use.player().uuid(), this, now, millis);
    cue(use.player().location().add(0D, 1D, 0D), FxCue.of(BrewingDeclarations.Cues.DIGGERS_DRILL), FxPriority.TRANSITION, FxKind.AESTHETIC, use.player(),
        (FxEmitter fallback) -> fallback
        .particle(Particles.CRIT, 8, 0.3D, 0.4D, 0.3D, 0.1D, 0D));
    return Outcome.INSTANT;
  }

  private int bonusBlocks(PlayerRef player) {
    ExcavationTunneler tunneler = PairAbility.owned(ExcavationTunneler.ID, ExcavationTunneler.class);
    if (tunneler == null || !tunneler.isEnabled()) {
      return getConfig().fallbackBonusBlocks;
    }
    return tunneler.getBonusBlocks(Math.max(1, Brews.parentLevel(tunneler, player)));
  }

  @ConfigDescription("Your Haste brew drunk with a shovel makes every dig carve Tunneler's plane while it lasts.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Longest the carving lasts at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep it going longer.")
    long[] longestMillisByLevel = {30_000L, 45_000L, 60_000L};
    @ConfigDoc(value = "Shovel durability each extra block costs.", impact = "Higher values wear the shovel faster.")
    int durabilityPerBlock = 1;
    @ConfigDoc(value = "Extra blocks per dig when Tunneler is disabled.", impact = "Higher values carve more per dig.")
    int fallbackBonusBlocks = 4;
  }
}
