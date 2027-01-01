package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.field.Anchor;
import art.arcane.adapt.api.field.AnchorPort;
import art.arcane.adapt.api.field.AnchorSpec;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.adaptation.chronos.ChronosStasis;
import art.arcane.adapt.content.adaptation.chronos.ChronosStasisField;
import art.arcane.adapt.content.adaptation.chronos.upgraded.FrozenMoment;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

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
  /** The banked notches ringing the dome: one sand grain per block broken, up to the cap. */
  public static final Id BANK_CUE = Id.adapt("chronos/fast_hours_bank");
  private static final Id BANK_CHANNEL = Id.adapt("chronos/fast_hours");
  private static final int REFRESH_TICKS = 10;

  private final StasisKit.FieldWatch fields = new StasisKit.FieldWatch(this, this::opened);
  private final Map<StasisKit.Field, Bonus> bonuses = new ConcurrentHashMap<>();

  public FastHours(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("golden_pickaxe"));
    requires(ChronosStasisField.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().hasteAmplifierByLevel, level) + 1D, 0), 1);
    statLore(v, Format.duration(getConfig().extendTicksPerBlock * 50D, 1), 2);
    statLore(v, Format.f(byLevel(getConfig().maxTimeByLevel, level), 2) + "x", 3);
    statLore(v, TextFormat.RED, "* ", "1", 4);
  }

  private void opened(StasisKit.Field field) {
    if (field == null) {
      return;
    }
    PlayerRef owner = AdaptApi.platform().host().player(field.owner());
    int level = owner == null ? 0 : getActiveLevel(owner);
    int cap = (int) Math.round(field.ticks() * Math.max(0D, byLevel(getConfig().maxTimeByLevel, level) - 1D));
    Bonus bonus = new Bonus(cap, field.ticks());
    bonuses.put(field, bonus);
    bonus.anchor = AnchorPort.current().place(field.center(), new AnchorSpec(BANK_CHANNEL,
        field.owner() + ":" + field.center().blockX() + ":" + field.center().blockY() + ":" + field.center().blockZ(),
        new FxCue(BANK_CUE, bankArgs(field, bonus)), field.ticks() * ChronosStasis.EXTEND_ROOM, false)).orElse(null);
    field.onEnd(() -> {
      bonuses.remove(field);
      Anchor anchor = bonus.anchor;
      if (anchor != null) {
        anchor.remove();
      }
      carryOn(field, bonus.earned.get() - bonus.extended.get(), bonus.paid);
    });
  }

  /**
   * Stretches the live bubble by what the field just earned, so the dome runs straight on into its banked time with no
   * close and reopen; the first stretch of a field takes its one amethyst shard. What cannot be stretched (no live
   * bubble, or no shard yet) is left for {@link #carryOn} when the field ends.
   */
  private void bank(StasisKit.Field field, Bonus bonus, int ticks) {
    FrozenMoment moment = StasisKit.frozenMoment();
    if (ticks <= 0 || moment == null || !moment.stasis.insideOwnBubble(field.owner(), field.center())) {
      return;
    }
    if (!bonus.paid) {
      PlayerRef owner = AdaptApi.platform().host().player(field.owner());
      if (owner == null || !payShard(owner)) {
        return;
      }
      bonus.paid = true;
    }
    if (!moment.stasis.extend(field.owner(), field.center(), ticks)) {
      return;
    }
    bonus.extended.addAndGet(ticks);
    fields.extend(field, ticks);
    showBank(field, bonus);
  }

  /** Redraws the banked notches; past the field's own time they run down as the dome spends them. */
  private void showBank(StasisKit.Field field, Bonus bonus) {
    Anchor anchor = bonus.anchor;
    if (anchor == null || field.ended() || !anchor.active()) {
      return;
    }
    anchor.update(bankArgs(field, bonus));
    if (bonus.refreshing) {
      return;
    }
    bonus.refreshing = true;
    long untilOwnEnd = bonus.ownEndsAt - System.currentTimeMillis();
    long delay = untilOwnEnd > 0L ? (untilOwnEnd / 50L) + 1L : REFRESH_TICKS;
    AdaptApi.scheduler().runAt(field.center(), () -> {
      bonus.refreshing = false;
      showBank(field, bonus);
    }, delay);
  }

  private FxArgs bankArgs(StasisKit.Field field, Bonus bonus) {
    int perBlock = Math.max(1, getConfig().extendTicksPerBlock);
    long bankEndsAt = bonus.ownEndsAt + (bonus.extended.get() * 50L);
    long bankLeft = Math.max(0L, bankEndsAt - Math.max(System.currentTimeMillis(), bonus.ownEndsAt));
    int notches = (int) Math.min(bonus.cap / perBlock, (bankLeft + (perBlock * 50L) - 1L) / (perBlock * 50L));
    return FxArgs.builder().number("radius", field.radius()).integer("banked", notches)
        .integer("cap", Math.max(1, bonus.cap / perBlock)).build();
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

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (!fields.any() || !ItemKinds.isPickaxe(player.inventory().mainHand())) {
      return;
    }
    StasisKit.Field field = fields.around(player.uuid(), player.location());
    Bonus bonus = field == null ? null : bonuses.get(field);
    if (bonus != null && getActiveLevel(player) > 0) {
      bank(field, bonus, bonus.earn(getConfig().extendTicksPerBlock));
      ChronosFidelity.accent(this, e.block().location().add(0.5D, 0.5D, 0.5D), ChronosCues.ACCEL, FxArgs.EMPTY,
          player);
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
   * inventory, unless a stretch of this field already took it; without one the field ends and the owner is told once.
   */
  private void carryOn(StasisKit.Field field, int earnedTicks, boolean paid) {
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
      if (!paid && !payShard(owner)) {
        moment.stasis.retire(bubble);
        HudStatus.show(owner, Text.key(PairMessages.signatureKey(getSlot()) + ".no_shard").resolve(owner));
        return;
      }
      moment.holdNextField(owner, endsAt);
      fields.open(field.owner(), field.center(), field.radius(), earnedTicks);
    }, 1L);
  }

  private boolean payShard(PlayerRef owner) {
    return payItemCost(owner, "shard", AdaptApi.platform().host().items().create(StasisKit.AMETHYST_SHARD, 1), 1,
        () -> owner.inventory().removeItem(StasisKit.AMETHYST_SHARD, 1) == 1);
  }

  /** Ticks a field has earned from breaks, never past its cap. */
  private static final class Bonus {
    private final int cap;
    private final long ownEndsAt;
    private final AtomicInteger earned = new AtomicInteger();
    private final AtomicInteger extended = new AtomicInteger();
    private volatile @Nullable Anchor anchor;
    private volatile boolean refreshing;
    private volatile boolean paid;

    private Bonus(int cap, int ownTicks) {
      this.cap = cap;
      this.ownEndsAt = System.currentTimeMillis() + (ownTicks * 50L);
    }

    /** Banks {@code ticks} more, never past the cap; returns what was actually added. */
    private int earn(int ticks) {
      int before = earned.getAndUpdate((int now) -> Math.min(cap, now + ticks));
      return Math.min(cap, before + ticks) - before;
    }
  }

  @ConfigDescription("Mining inside your own field gives Haste, and each break there keeps the field up longer.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Haste amplifier inside the field at levels 1, 2 and 3; 0 is Haste I.", impact = "Higher values mine faster.")
    int[] hasteAmplifierByLevel = {1, 2, 3};
    @ConfigDoc(value = "Ticks each block broken inside the field adds to it.", impact = "Higher values keep the field up longer per block.")
    int extendTicksPerBlock = 10;
    @ConfigDoc(value = "Longest a field can last with its added time, as a multiple of its own time, at levels 1, 2 and 3.", impact = "Higher values let mining hold the field longer.")
    double[] maxTimeByLevel = {1.25D, 1.5D, 2D};
  }
}
