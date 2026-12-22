package art.arcane.adapt.api.mutation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.api.text.TextKeys;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * One hand-made mutation ability, filling one {@link AbilitySlot} of a pair. Registered with
 * {@code ContentRegistrar.signature} by any addon, for a pair of any addons' skills.
 *
 * <p>A signature listens, ticks and loads config like an adaptation, but no player learns it: its level for a
 * player is their level in the mutated adaptation that holds its slot, which keeps the slot's price and power slot.
 *
 * <p>A subclass has a constructor taking the {@link MutationSlot}, which it passes to {@code super}, registers a
 * config that extends {@link Config}, and calls {@link #fire} from its {@code @Handle} methods once its action
 * happened. The engine then checks the level, the cooldown and the farm rule, runs {@link #run} and plays the
 * pair's sounds.
 *
 * <p>Its messages are in the registering addon's bundle under {@link TextKeys#pair}: {@code .name},
 * {@code .description} and the stat labels {@code .lore1}, {@code .lore2}.
 *
 * @param <C> the signature's config
 */
@ApiStatus.Experimental
public abstract class Signature<C extends Signature.Config> extends SimpleAdaptation<C> {
  /**
   * The most targets of one use that get an accent of their own, played with the light sound; the activation cue and
   * sound play once per use whatever the number of targets.
   */
  public static final int ACCENT_CAP = 3;

  private final MutationSlot slot;
  private final List<MutationTool<?>> tools = new ArrayList<>(1);
  private final List<Id> required = new ArrayList<>(1);

  /**
   * @param slot the mutation slot this signature fills
   */
  protected Signature(MutationSlot slot) {
    super(id(slot));
    this.slot = slot;
    setLocalizationKey(TextKeys.pair(Engine.bridge().mutations().signatureOwner(slot), slot));
  }

  /**
   * The id a signature registers under: the mutated skill's id followed by {@code /signature/<slot>}, such as
   * {@code adapt:mutated/swords/adapt/stealth/signature/first}, whichever addon registers it.
   */
  public static Id id(MutationSlot slot) {
    return slot.pair().child("signature/" + slot.adaptationKey());
  }

  /** The effect. {@code use.adaptation()} is the mutated adaptation holding its slot, {@code use.level()} its level. */
  public abstract Outcome run(BlockUse use);

  /** Whether the effect gives items, XP, healing, repairs or growth; then it does not run for a farmed action. */
  public boolean paysOut() {
    return false;
  }

  /**
   * Whether this ability never plays the pair's activation sounds, hand gesture or lingering tick, because its own
   * effect is the whole of its feedback or it fires too often to voice each time.
   */
  public boolean quietVoice() {
    return false;
  }

  /** How long after a landed run at {@code level} it waits, in milliseconds; 0 for none. */
  public abstract long cooldownMillis(int level);

  /** The sounds of the pair's lead skill. */
  public final SoundPalette getSoundPalette() {
    return Engine.bridge().mutations().kit(slot.pair().lead()).sounds();
  }

  /** Stat lines shown on the mutated adaptation holding its slot; label them with {@code statLore(lines, value, n)}. */
  public void addSignatureStats(int level, StatLines lines) {
  }

  /**
   * The action happened: the engine runs the effect for the player if they hold the pair's mutation and this slot's
   * adaptation at an active level, every {@linkplain #requires required} adaptation works for them, it is ready, and
   * (for an effect that {@linkplain #paysOut pays out}) neither {@code farmed} nor a farmed target. Nothing runs while
   * another mutation effect of the player is running. A landed run starts the cooldown and, unless the outcome is not
   * {@linkplain Outcome#voiced voiced} or this signature has a {@linkplain #quietVoice quiet voice}, plays the pair's
   * cue and for a lasting outcome the lingering tick.
   *
   * @return true when the effect ran and landed
   */
  protected final boolean fire(PlayerRef player, @Nullable EntityRef target, @Nullable Loc at, boolean farmed) {
    return usable() && requirementsMet(player) && Engine.bridge().mutations().fire(this, player, target, at, farmed);
  }

  /**
   * As {@link #fire}, for an offer the platform may prepare again and again for one job, such as an anvil cost or
   * enchanting table offers: every prepare of the job runs the effect while it is ready, and a landed run is held as
   * the player's quote instead of starting the cooldown. Call {@link #spendQuote} when the player takes the result,
   * and {@link #dropQuote} when a prepare no longer qualifies; closing the menu drops it too.
   *
   * @return true when the effect ran and landed
   */
  protected final boolean quote(PlayerRef player, @Nullable EntityRef target, @Nullable Loc at, boolean farmed) {
    if (!usable() || !requirementsMet(player)) {
      dropQuote(player);
      return false;
    }
    return Engine.bridge().mutations().quote(this, player, target, at, farmed);
  }

  /** The player took the quoted job: starts the cooldown and plays the cue. False when nothing was quoted. */
  protected final boolean spendQuote(PlayerRef player) {
    return Engine.bridge().mutations().spendQuote(this, player);
  }

  /** Drops the player's quote, as when the job changed and no longer qualifies. */
  protected final void dropQuote(PlayerRef player) {
    Engine.bridge().mutations().dropQuote(this, player);
  }

  /** Whether {@link #fire} would run the effect for the player now, farm rule aside, without running it. */
  protected final boolean readyToFire(PlayerRef player) {
    return usable() && requirementsMet(player) && Engine.bridge().mutations().ready(this, player);
  }

  /**
   * Declares adaptations of any skill this ability needs before it can run, such as an original whose item or state it
   * uses. Name the original even when an upgrade replaces it once its skill is mutated: the level that upgrade lends
   * counts, and menus name the upgrade to such a player. Call it in the constructor.
   */
  protected final void requires(Id... adaptations) {
    for (Id adaptation : adaptations) {
      Id id = Objects.requireNonNull(adaptation, "adaptation");
      if (!required.contains(id)) {
        required.add(id);
      }
    }
  }

  /** The adaptations {@link #requires} declared, in declaration order. */
  public final List<Id> getRequired() {
    return List.copyOf(required);
  }

  /**
   * Whether {@code required} works for the player: registered, and at an active level of its own while enabled or
   * lent by an enabled upgrade that replaces it.
   */
  public static boolean works(Id required, PlayerRef player) {
    return Mutations.workingLevel(AdaptApi.content().adaptation(required).orElse(null), player) > 0;
  }

  /** Whether every adaptation {@link #requires} declared {@linkplain #works works} for the player. */
  public final boolean requirementsMet(PlayerRef player) {
    for (Id id : required) {
      if (!works(id, player)) {
        return false;
      }
    }
    return true;
  }

  /** The mutation slot this signature fills. */
  public final MutationSlot getSlot() {
    return slot;
  }

  /**
   * The knowledge price and level count of the ability holding this slot; {@link MutationPrice#ABILITY} unless
   * overridden. It must return the same price on every call.
   */
  public MutationPrice price() {
    return MutationPrice.ABILITY;
  }

  /** {@link #price()}'s level count; a config cannot change it. */
  @Override
  public final int getMaxLevel() {
    return price().maxLevel();
  }

  /** Whether it may run now: enabled in its config and both parent skills registered and enabled. */
  public final boolean usable() {
    return isEnabled() && Engine.bridge().mutations().parentsEnabled(slot.pair());
  }

  @Override
  public final void addStats(int level, StatLines lines) {
  }

  /** Signatures never pay skill XP, not even through an original's code they reuse. */
  @Override
  public final double payableXp(PlayerRef player, double amount) {
    return 0D;
  }

  /** Registers a tool this signature hands out; its recipes are gated at the tool's required level. */
  protected final <T extends MutationTool<?>> T registerTool(T tool) {
    tools.add(tool);
    registerItem(tool.item());
    tool.giveForms().forEach(this::registerGiveItem);
    for (RecipeSpec recipe : tool.recipes()) {
      registerRecipe(recipe.withRequiredLevel(Math.max(recipe.requiredLevel(), tool.requiredLevel())));
    }
    return tool;
  }

  /** The tools this signature registered, in registration order. */
  public final List<MutationTool<?>> getTools() {
    return List.copyOf(tools);
  }

  /** Every signature's config extends this. */
  public static class Config extends AdaptationConfig {
    public Config() {
      baseCost = 0;
      initialCost = 0;
    }
  }
}
