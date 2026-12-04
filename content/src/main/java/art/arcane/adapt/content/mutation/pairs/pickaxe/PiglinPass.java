package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mob.AccentPort;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pickaxes leading Nether, second ability: mining nether gold ore, then gilded blackstone, then gold blocks does not
 * anger the piglins that see it, while Piglin Broker has you on its books.
 */
public final class PiglinPass extends PairAbility<PiglinPass.Config> {
  private static final Id PIGLIN = Id.minecraft("piglin");
  private static final Id PIGLIN_BROKER = Id.adapt("nether/piglin_broker");
  private static final long NOD_GAP_MILLIS = 3000L;
  private static final int NOD_MEMORY = 256;
  private final Map<UUID, Long> passes = new ConcurrentHashMap<>();
  private final Map<UUID, Long> nodded = new ConcurrentHashMap<>();

  public PiglinPass(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("gilded_blackstone"));
    requires(PIGLIN_BROKER);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, level >= 3 ? 3 : level, 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (e.protectionProbe()) {
      return;
    }
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (level <= 0 || !gold(e.block().type(), level) || !ItemKinds.isPickaxe(player.inventory().mainHand())
        || PickaxeSignals.active(PIGLIN_BROKER, player) == null) {
      return;
    }
    fire(player, null, e.block().center(), false);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityTargetEvent e) {
    if (e.isCancelled() || !PIGLIN.equals(e.entity().type()) || !(e.target() instanceof PlayerRef player)) {
      return;
    }
    Long until = passes.get(player.uuid());
    if (until == null) {
      return;
    }
    if (until < System.currentTimeMillis()) {
      passes.remove(player.uuid());
      return;
    }
    e.setCancelled(true);
    long now = System.currentTimeMillis();
    Long last = nodded.get(e.entity().uuid());
    if (last == null || now - last > NOD_GAP_MILLIS) {
      if (nodded.size() > NOD_MEMORY) {
        nodded.values().removeIf((Long at) -> now - at > NOD_GAP_MILLIS);
      }
      nodded.put(e.entity().uuid(), now);
      cue(e.entity(), new FxCue(PickaxesDeclarations.CUE_PIGLIN_NOD, FxArgs.EMPTY), FxPriority.AMBIENT,
          FxKind.AESTHETIC,
          player, (FxEmitter fallback) -> {
          });
      AccentPort.current().play(e.entity(), AccentPort.Accent.OFFER);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    passes.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    passes.put(use.player().uuid(), System.currentTimeMillis() + getConfig().passMillis);
    return Outcome.INSTANT;
  }

  static boolean gold(Id type, int level) {
    return switch (type.path()) {
      case "nether_gold_ore" -> true;
      case "gilded_blackstone" -> level >= 2;
      case "gold_block", "raw_gold_block" -> level >= 3;
      default -> false;
    };
  }

  @ConfigDescription("Mining gold in the Nether does not anger piglins while Piglin Broker has you on its books.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Milliseconds after a gold break that piglins stay calm toward you.", impact = "Higher values cover slower mining.")
    long passMillis = 10_000L;
  }
}
