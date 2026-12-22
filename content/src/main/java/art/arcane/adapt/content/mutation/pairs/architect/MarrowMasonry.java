package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.architect.ArchitectFoundation;
import art.arcane.adapt.content.adaptation.tragoul.BloodCost;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;

/**
 * Architect leading Tragoul, second ability: when Magic Foundation runs out and leaves you over the drop, it keeps
 * going on stored blood and spare health, stopping before you get too low.
 */
public final class MarrowMasonry extends PairAbility<MarrowMasonry.Config> {
  private static final Id BONE_BLOCK = Id.minecraft("bone_block");
  private final Map<UUID, Integer> owed = playerState();
  private final Map<UUID, Window> windows = playerState();

  public MarrowMasonry(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone_block"));
    requires(ArchitectFoundation.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().blocksPerHealthByLevel, level), 1);
    statLore(v, Format.f(byLevel(getConfig().stopHeartsByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (ArchitectFoundation.holding(player) && !player.isOnGround() && getActiveLevel(player) > 0 && Footing.using(player)
        && Footing.under(player).isAir()) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    BlockRef under = Footing.under(player);
    double floor = byLevel(getConfig().stopHeartsByLevel, use.level()) * 2D;
    long now = System.currentTimeMillis();
    Window window = windows.get(player.uuid());
    if (window == null || now - window.start() >= getConfig().windowMillis) {
      window = new Window(now, 0);
    }
    if (window.laid() >= getConfig().blocksPerWindow || !under.isAir() || BloodCost.available(player, floor) < 1D
        || !Footing.lay(this, player, under, BONE_BLOCK)) {
      return Outcome.MISSED;
    }
    windows.put(player.uuid(), new Window(window.start(), window.laid() + 1));
    int laid = owed.getOrDefault(player.uuid(), 0) + 1;
    if (laid >= byLevel(getConfig().blocksPerHealthByLevel, use.level())
        && BloodCost.pay(player, 1D, floor, false)) {
      laid = 0;
    }
    owed.put(player.uuid(), laid);
    cue(under.center(), FxCue.of(ArchitectDeclarations.Cues.MARROW_KNIT), FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.sound(Sounds.BLOCK_BONE_BLOCK_PLACE, 0.7F, 0.9F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("When Magic Foundation runs out of glass, build a crossing from bone blocks. Stored blood pays before spare health. The block allowance recovers every 90 seconds.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Bone blocks laid for each point of stored blood or health at levels 1, 2 and 3.", impact = "Higher values build more per health.")
    int[] blocksPerHealthByLevel = {4, 8, 16};
    @ConfigDoc(value = "Hearts left at which it stops at levels 1, 2 and 3.", impact = "Lower values let it build until you are nearly dead.")
    double[] stopHeartsByLevel = {3D, 2D, 1D};
    @ConfigDoc(value = "Most bone blocks laid within one window.", impact = "Higher values let one player turn more health into bone blocks.")
    int blocksPerWindow = 32;
    @ConfigDoc(value = "Length of the bone block window, in milliseconds, counted from its first block.", impact = "Lower values refill the bone block allowance sooner.")
    long windowMillis = 90_000L;
  }

  private record Window(long start, int laid) {
  }
}
