package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.menu.MenuSheet;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.LearnerRoutes;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * What every built-in mutation ability shares: its messages under {@link PairMessages#signatureKey}, its config, its
 * icon, a cooldown per level from that config, and the handler's event carried into {@link #run}.
 *
 * @param <C> the ability's config
 */
public abstract class PairAbility<C extends PairAbility.Config> extends Signature<C> implements LearnerRoutes.OptIn {
  private static final ThreadLocal<Object> CONTEXT = new ThreadLocal<>();

  protected PairAbility(MutationSlot slot, Class<C> config, Id icon) {
    super(slot);
    setLocalizationKey(PairMessages.signatureKey(slot));
    registerConfiguration(config);
    setIcon(icon);
  }

  /** Registers {@code factory} for the built-in pair {@code lead} leading {@code partner} in {@code slot}. */
  public static void register(ContentRegistrar registrar, String lead, String partner, AbilitySlot slot,
                              Function<MutationSlot, ? extends Signature<?>> factory) {
    registrar.signature(Id.adapt(lead), Id.adapt(partner), slot, factory);
  }

  /** Registers an item {@code /adapt give} hands out, {@code name} below this pair's id. */
  protected final void registerPairItem(String name, Supplier<ItemRef> factory) {
    registerGiveItem(getSlot().pair().child(name), factory);
  }

  /** {@link Config#cooldownMillisByLevel} at {@code level}. */
  @Override
  public long cooldownMillis(int level) {
    return Math.max(0L, byLevel(getConfig().cooldownMillisByLevel, level));
  }

  /**
   * {@link #fire(PlayerRef, EntityRef, Loc, boolean)} with {@code context}, usually the handler's event, readable
   * through {@link #context} while {@link #run} runs.
   */
  protected final boolean fire(PlayerRef player, @Nullable EntityRef target, @Nullable Loc at, boolean farmed,
                               Object context) {
    return within(context, () -> fire(player, target, at, farmed));
  }

  /** {@link #quote(PlayerRef, EntityRef, Loc, boolean)} with {@code context}, as {@link #fire} carries it. */
  protected final boolean quote(PlayerRef player, @Nullable EntityRef target, @Nullable Loc at, boolean farmed,
                                Object context) {
    return within(context, () -> quote(player, target, at, farmed));
  }

  private static boolean within(Object context, BooleanSupplier action) {
    Object previous = CONTEXT.get();
    CONTEXT.set(context);
    try {
      return action.getAsBoolean();
    } finally {
      if (previous == null) {
        CONTEXT.remove();
      } else {
        CONTEXT.set(previous);
      }
    }
  }

  /** The context the current {@link #fire} passed when it is a {@code type}, else null. */
  protected static <T> @Nullable T context(Class<T> type) {
    Object context = CONTEXT.get();
    return type.isInstance(context) ? type.cast(context) : null;
  }

  /** The page this ability opens from its entry in the pair book, or null when it has none. */
  protected @Nullable MenuSheet bookPage(PlayerRef player) {
    return null;
  }

  /** The value for {@code level} from one value per level, level 1 first; the last one past the end. */
  public static double byLevel(double[] values, int level) {
    return values[index(values.length, level)];
  }

  /** The value for {@code level} from one value per level, level 1 first; the last one past the end. */
  public static long byLevel(long[] values, int level) {
    return values[index(values.length, level)];
  }

  /** The value for {@code level} from one value per level, level 1 first; the last one past the end. */
  public static int byLevel(int[] values, int level) {
    return values[index(values.length, level)];
  }

  /** {@code atFirstLevel} at level 1, rising in a line to {@code atTopLevel} at {@code topLevel}. */
  public static double scaled(int level, int topLevel, double atFirstLevel, double atTopLevel) {
    double power = topLevel <= 1 ? 1D : Math.min(1D, Math.max(0D, (level - 1D) / (topLevel - 1D)));
    return atFirstLevel + ((atTopLevel - atFirstLevel) * power);
  }

  /** "On" or "Off" in the server's language, the value of a stat line that tells whether a level has a part. */
  protected static String onOff(boolean on) {
    return Text.key(on ? "adapt.preferences.on" : "adapt.preferences.off").resolve();
  }

  /** The registered adaptation {@code id}, such as a parent's original or upgrade, when it is a {@code type}. */
  public static <T> @Nullable T owned(Id id, Class<T> type) {
    return AdaptApi.content().adaptation(id).filter(type::isInstance).map(type::cast).orElse(null);
  }

  private static int index(int length, int level) {
    if (length == 0) {
      throw new IllegalArgumentException("A per-level value list is empty");
    }
    return Math.min(length - 1, Math.max(0, level - 1));
  }

  /** Every ability's config extends this; set {@link #cooldownMillisByLevel} in the subclass constructor. */
  public static class Config extends Signature.Config {
    @ConfigDoc(value = "Cooldown after the ability fires, at levels 1, 2 and 3, in milliseconds.", impact = "Higher values make it fire less often; 0 means no cooldown.")
    protected long[] cooldownMillisByLevel = {0L, 0L, 0L};
  }
}
