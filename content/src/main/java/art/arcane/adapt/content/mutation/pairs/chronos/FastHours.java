package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.chronos.ChronosStasis;
import art.arcane.adapt.content.adaptation.chronos.upgraded.FrozenMoment;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Chronos leading Pickaxe, first ability: mining inside your own field comes with Haste, and every block broken there
 * earns the bubble time it picks back up, for one amethyst shard, when it would end. Earthshaker already bores without
 * sneaking.
 */
public final class FastHours extends PairAbility<FastHours.Config> {
  private static final Id HASTE = Id.minecraft("haste");
  private static final int HASTE_TICKS = 40;

  private final StasisKit.FieldWatch fields = new StasisKit.FieldWatch(this);
  private final Map<StasisKit.Field, Bonus> bonuses = new ConcurrentHashMap<>();

  public FastHours(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("golden_pickaxe"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().hasteAmplifierByLevel, level) + 1D, 0), 1);
    statLore(v, Format.duration(getConfig().extendTicksPerBlock * 50D, 1), 2);
    statLore(v, Format.f(byLevel(getConfig().maxTimeByLevel, level), 2) + "x", 3);
    statLore(v, TextFormat.RED, "* ", "1", 4);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void landing(ProjectileHitEvent e) {
    fields.landing(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void landed(ProjectileHitEvent e) {
    StasisKit.Field field = fields.landed(e);
    if (field == null) {
      return;
    }
    PlayerRef owner = AdaptApi.platform().host().player(field.owner());
    int level = owner == null ? 0 : getActiveLevel(owner);
    int cap = (int) Math.round(field.ticks() * Math.max(0D, byLevel(getConfig().maxTimeByLevel, level) - 1D));
    Bonus bonus = new Bonus(cap);
    bonuses.put(field, bonus);
    field.onEnd(() -> {
      bonuses.remove(field);
      carryOn(field, bonus.earned.get());
    });
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockDamageEvent e) {
    PlayerRef player = e.player();
    if (!fields.any() || !ItemKinds.isPickaxe(player.inventory().mainHand()) || getActiveLevel(player) <= 0
        || fields.around(player.uuid(), player.location()) == null) {
      return;
    }
    fire(player, null, e.block().location(), false, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (!fields.any() || !ItemKinds.isPickaxe(player.inventory().mainHand())) {
      return;
    }
    StasisKit.Field field = fields.around(player.uuid(), player.location());
    Bonus bonus = field == null ? null : bonuses.get(field);
    if (bonus != null && getActiveLevel(player) > 0) {
      bonus.earn(getConfig().extendTicksPerBlock);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    fields.endAll(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int amplifier = byLevel(getConfig().hasteAmplifierByLevel, use.level());
    EffectInstance current = player.effect(HASTE);
    boolean fresh = current == null || current.amplifier() < amplifier;
    if (current != null && current.amplifier() > amplifier) {
      return Outcome.MISSED;
    }
    player.addEffect(EffectInstance.of(HASTE, HASTE_TICKS, amplifier).withParticles(false));
    return fresh ? Outcome.INSTANT : Outcome.MISSED;
  }

  /**
   * Opens the time the field earned as a fresh bubble on the same spot for one amethyst shard from the owner's
   * inventory; without one the field ends and the owner is told once.
   */
  private void carryOn(StasisKit.Field field, int earnedTicks) {
    FrozenMoment moment = StasisKit.frozenMoment();
    PlayerRef owner = AdaptApi.platform().host().player(field.owner());
    if (earnedTicks <= 0 || moment == null || owner == null || !owner.isOnline()) {
      return;
    }
    AdaptApi.scheduler().runEntity(owner, () -> {
      long now = System.currentTimeMillis();
      long endsAt = now + (earnedTicks * 50L);
      ChronosStasis.StasisBubble bubble = moment.stasis.open(owner, field.center(), field.radius(), now, endsAt);
      if (bubble == null) {
        return;
      }
      if (!payItemCost(owner, "shard", AdaptApi.platform().host().items().create(StasisKit.AMETHYST_SHARD, 1), 1,
          () -> owner.inventory().removeItem(StasisKit.AMETHYST_SHARD, 1) == 1)) {
        moment.stasis.retire(bubble);
        owner.sendActionBar(Text.key(PairMessages.signatureKey(getSlot()) + ".no_shard").resolve(owner));
        return;
      }
      moment.holdNextField(owner, endsAt);
      fields.open(field.owner(), field.center(), field.radius(), earnedTicks);
    }, 1L);
  }

  /** Ticks a field has earned from breaks, never past its cap. */
  private static final class Bonus {
    private final int cap;
    private final AtomicInteger earned = new AtomicInteger();

    private Bonus(int cap) {
      this.cap = cap;
    }

    private void earn(int ticks) {
      earned.updateAndGet((int now) -> Math.min(cap, now + ticks));
    }
  }

  @ConfigDescription("Mining inside your own field gives Haste, and each break there keeps the field up longer.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Haste amplifier inside the field at levels 1, 2 and 3; 0 is Haste I.", impact = "Higher values mine faster.")
    int[] hasteAmplifierByLevel = {0, 1, 2};
    @ConfigDoc(value = "Ticks each block broken inside the field adds to it.", impact = "Higher values keep the field up longer per block.")
    int extendTicksPerBlock = 10;
    @ConfigDoc(value = "Longest a field can last with its added time, as a multiple of its own time, at levels 1, 2 and 3.", impact = "Higher values let mining hold the field longer.")
    double[] maxTimeByLevel = {1.25D, 1.5D, 2D};
  }
}
