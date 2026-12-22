package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.enchanting.upgraded.Soulforged;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.HarvestMoon;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.enchanting.EnchantingPairKit;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Herbalism leading Enchanting, first ability: every naturally grown crop a Harvest Moon sweep takes pays experience
 * orbs at the player's feet, which charge a Soulforged link as they are picked up; a chargeable book carried in hand or
 * on the hotbar takes them at a higher rate instead. A rolling hourly cap bounds it.
 */
public final class HarvestLore extends PairAbility<HarvestLore.Config> implements HarvestMoon.PickHook {
  static final String CUE = "lore_glean";
  private static final long HOUR_MILLIS = 3_600_000L;
  private final Map<UUID, Deque<long[]>> paid = new ConcurrentHashMap<>();

  public HarvestLore(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("experience_bottle"));
    requires(HarvestMoon.ID, Soulforged.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, String.valueOf(byLevel(getConfig().pointsPerCropByLevel, level)), 1);
  }

  @Override
  public void picked(PlayerRef player, BlockRef target, boolean farmed, List<HarvestMoon.Pick> picks) {
    int natural = 0;
    for (HarvestMoon.Pick pick : picks) {
      natural += pick.farmed() ? 0 : 1;
    }
    if (natural > 0 && getActiveLevel(player) > 0) {
      fire(player, null, target.center(), false, new Picked(natural));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    paid.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    Picked crops = context(Picked.class);
    if (crops == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int points = allowance(player, crops.count() * byLevel(getConfig().pointsPerCropByLevel, use.level()));
    if (points <= 0) {
      return Outcome.MISSED;
    }
    int slot = EnchantingPairKit.bookSlot(player);
    boolean book = slot >= 0 && EnchantingPairKit.chargeSlot(player, slot,
        (int) Math.round(points * getConfig().bookChargeFactor));
    if (!book) {
      player.world().spawnExperience(player.location().position(), points);
    }
    addStat(player, "herbalism.harvest_lore.points", points);
    Vec3 toward = player.location().position().subtract(use.center().position());
    HerbalismFidelity.cue(this, use.center(), CUE, FxArgs.builder().integer("points", points).vector("toward", toward)
            .flag("book", book).build(), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx
            .particle(Particles.ENCHANT, 6, 0D, 0.3D, 0D, 0.3D, 0.05D)
            .sound(Sounds.ENTITY_EXPERIENCE_ORB_PICKUP, 0.3F, 1.2F));
    return Outcome.QUIET;
  }

  /** How many of {@code want} points the player may still be paid this hour; the grant is logged. */
  private int allowance(PlayerRef player, int want) {
    Deque<long[]> log = paid.computeIfAbsent(player.uuid(), (UUID id) -> new ArrayDeque<>());
    long now = AdaptApi.clock().millis();
    synchronized (log) {
      while (!log.isEmpty() && now - log.peekFirst()[0] >= HOUR_MILLIS) {
        log.pollFirst();
      }
      int used = 0;
      for (long[] entry : log) {
        used += (int) entry[1];
      }
      int grant = Math.max(0, Math.min(want, getConfig().hourlyCap - used));
      if (grant > 0) {
        log.addLast(new long[]{now, grant});
      }
      return grant;
    }
  }

  private record Picked(int count) {
  }

  @ConfigDescription("Every naturally grown crop a Harvest Moon sweep takes pays experience at your feet, or charges a carried book faster.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Experience points each natural crop pays at levels 1, 2 and 3.", impact = "Higher values pay more experience per sweep.")
    int[] pointsPerCropByLevel = {2, 3, 4};
    @ConfigDoc(value = "Most experience points a player is paid in any rolling hour.", impact = "Higher values let big farms keep paying.")
    int hourlyCap = 3_000;
    @ConfigDoc(value = "How many charge points a carried enchanted book gains for each experience point paid.", impact = "Higher values upgrade books sooner.")
    double bookChargeFactor = 2D;
  }
}
