package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.content.adaptation.stealth.StealthFx;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stealth leading Enchanting, third ability: while you sneak, Item Snatch pulls enchanted books and enchanted gear
 * first, and from farther away than other drops.
 */
public final class EnchantedSnatch extends PairAbility<EnchantedSnatch.Config> {
  private static final Rgb GLINT = new Rgb(196, 120, 255);
  private static final double SIGHT_PAST_REACH = 3D;
  private static final int MARK_TICKS = 6;
  private final Map<UUID, Long> nextPulse = new ConcurrentHashMap<>();

  public EnchantedSnatch(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("experience_bottle"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().extraReachByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.LOW)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (!player.isSneaking()) {
      return;
    }
    long now = System.currentTimeMillis();
    Long next = nextPulse.get(player.uuid());
    if ((next != null && now < next) || getActiveLevel(player) <= 0) {
      return;
    }
    nextPulse.put(player.uuid(), now + getConfig().pulseMillis);
    markDrops(player);
    fire(player, null, player.location(), false);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    nextPulse.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    double reach = getConfig().snatchReach + byLevel(getConfig().extraReachByLevel, use.level());
    int pulled = 0;
    for (ItemEntityRef drop : StealthKit.drops(player, reach, getConfig().maxItems,
        (ItemEntityRef item) -> enchanted(item.item()) && canSnatchItem(player, item))) {
      Loc at = drop.location();
      if (UnarmedFx.flyIn(drop.item(), at, player)) {
        cue(at, new FxCue(StealthDeclarations.cue("glint_trail"), StealthFx.toward(at, player.location().add(0, 1, 0))
            .build()), FxPriority.TRAIL, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
        });
      }
      if (safeGiveItem(player, drop, drop.item().copy())) {
        pulled++;
      }
    }
    if (pulled == 0) {
      return Outcome.MISSED;
    }
    cue(player.location().add(0, 1, 0), new FxCue(StealthDeclarations.cue("snatch_glint"), FxArgs.builder()
            .integer("count", pulled).build()), FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.burst(Particles.ENCHANT, 8, 0.3D));
    return Outcome.INSTANT;
  }

  private void markDrops(PlayerRef player) {
    int level = getActiveLevel(player);
    if (!MarkPort.current().renders(player) || level <= 0) {
      return;
    }
    double sight = getConfig().snatchReach + byLevel(getConfig().extraReachByLevel, level) + SIGHT_PAST_REACH;
    for (ItemEntityRef drop : StealthKit.drops(player, sight, getConfig().maxItems,
        (ItemEntityRef item) -> enchanted(item.item()))) {
      UnarmedFx.outline(getId().toString(), player, drop, GLINT, MARK_TICKS);
    }
  }

  private static boolean enchanted(ItemRef item) {
    return !item.enchantments().isEmpty() || !item.storedEnchantments().isEmpty();
  }

  @Override
  public void unregister() {
    nextPulse.clear();
    super.unregister();
  }

  @ConfigDescription("While you sneak, Item Snatch pulls enchanted items first and from farther away.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks added to Item Snatch's reach for enchanted items at levels 1, 2 and 3.", impact = "Higher values grab enchanted loot from farther away.")
    double[] extraReachByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Item Snatch's own reach the bonus adds to, in blocks.", impact = "Higher values reach farther at every level.")
    double snatchReach = 3D;
    @ConfigDoc(value = "Most enchanted drops pulled on each pulse.", impact = "Bounds the work per pulse.")
    int maxItems = 16;
    @ConfigDoc(value = "Time between two pulls while you sneak, in milliseconds.", impact = "Lower values pull sooner but scan more.")
    long pulseMillis = 200L;
  }
}
