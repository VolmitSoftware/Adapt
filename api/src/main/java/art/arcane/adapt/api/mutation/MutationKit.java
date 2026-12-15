package art.arcane.adapt.api.mutation;

import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.ApiStatus;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Everything one skill brings to a mutation. A skill registers its kit with {@code registerMutationKit}.
 *
 * <p>Only a skill with a kit can be mutated. Two such skills can be merged, in either order, when each kit accepts the
 * other skill: by default a kit accepts every partner, and {@link Builder#partners} limits it to the skills it names.
 * A server can deny further pairs in its config. In every pair the mutation's name is one skill's noun and the
 * other's adjective. Its three abilities are hand-made signatures registered separately with
 * {@code ContentRegistrar.signature}.
 *
 * <p>What a kit holds:
 *
 * <ul>
 *   <li>the Fuel an upgrade of the partner skill spends when it overcharges;</li>
 *   <li>the words for the mutation's name, by default the messages {@code <skill key>.mutated.noun} and
 *       {@code .mutated.adjective};</li>
 *   <li>the upgraded adaptations a player can learn on a mutated line that contains the skill;</li>
 *   <li>four sounds and a tint, mixed with the other parent's when an ability or upgrade fires.</li>
 * </ul>
 *
 * <p>The emblem and trim drawn on mutated tiles come from the addon's asset bundle
 * ({@code textures/gui/emblem/<skill>.png}, {@code textures/gui/trim/<skill>.png}) and are generated from the tint
 * when absent.
 *
 * <p>Experimental: the kit contract, the upgrade, signature and tool types and the three ability slots may still
 * change in a minor release while the mutation system is tuned.
 */
@ApiStatus.Experimental
public final class MutationKit {
  private final Text noun;
  private final Text adjective;
  private final Supplier<? extends FuelBlock<?>> fuel;
  private final List<UpgradeDeclaration> upgrades;
  private final SoundPalette sounds;
  private final Rgb tint;
  private final Set<Id> partners;
  private final boolean quietActivations;

  private MutationKit(Builder builder) {
    this.noun = builder.noun;
    this.adjective = builder.adjective;
    this.fuel = Objects.requireNonNull(builder.fuel, "A kit needs a Fuel");
    this.sounds = Objects.requireNonNull(builder.sounds, "A kit needs sounds");
    this.tint = builder.tint;
    this.upgrades = List.copyOf(builder.upgrades);
    this.partners = Set.copyOf(builder.partners);
    this.quietActivations = builder.quietActivations;
  }

  /** An empty builder. */
  public static Builder builder() {
    return new Builder();
  }

  /** The noun the skill gives a mutation it leads; empty for the conventional message. */
  public Optional<Text> noun() {
    return Optional.ofNullable(noun);
  }

  /** The adjective the skill gives a mutation it joins as partner; empty for the conventional message. */
  public Optional<Text> adjective() {
    return Optional.ofNullable(adjective);
  }

  /** The factory of the skill's Fuel. */
  public Supplier<? extends FuelBlock<?>> fuel() {
    return fuel;
  }

  /** The upgraded adaptations the kit declares, in declaration order. */
  public List<UpgradeDeclaration> upgrades() {
    return upgrades;
  }

  /** The skill's four mutation sounds. */
  public SoundPalette sounds() {
    return sounds;
  }

  /** The colour the skill gives mutated tiles; empty for the skill's own colour. */
  public Optional<Rgb> tint() {
    return Optional.ofNullable(tint);
  }

  /** Whether pairs with this skill provide their own feedback in place of the shared gesture and sounds. */
  public boolean quietActivations() {
    return quietActivations;
  }

  /** Whether the kit lets its skill merge with {@code skill}: always, unless {@link Builder#partners} named others. */
  public boolean accepts(Id skill) {
    return partners.isEmpty() || partners.contains(skill);
  }

  /** Builds a {@link MutationKit}. A kit needs a Fuel and sounds; the Fuel may be set once. */
  public static final class Builder {
    private final List<UpgradeDeclaration> upgrades = new ArrayList<>();
    private final Set<Id> partners = new HashSet<>();
    private Supplier<? extends FuelBlock<?>> fuel;
    private Text noun;
    private Text adjective;
    private SoundPalette sounds;
    private Rgb tint;
    private boolean quietActivations;

    private Builder() {
    }

    /** Suppress the shared activation effects for both orders of a pair containing this skill. */
    public Builder quietActivations() {
      quietActivations = true;
      return this;
    }

    /** Names the mutation words explicitly instead of by the conventional keys. */
    public Builder words(Text noun, Text adjective) {
      this.noun = Objects.requireNonNull(noun, "noun");
      this.adjective = Objects.requireNonNull(adjective, "adjective");
      return this;
    }

    /**
     * Sets the Fuel.
     *
     * @throws IllegalStateException when the Fuel was already set
     */
    public Builder fuel(Supplier<? extends FuelBlock<?>> factory) {
      if (fuel != null) {
        throw new IllegalStateException("A kit has one Fuel");
      }
      this.fuel = Objects.requireNonNull(factory, "factory");
      return this;
    }

    /**
     * Declares an upgraded adaptation that stands in for {@code sources}, adaptations of the same skill, and keeps
     * the code of those in {@code fuses} running at the level it lends; see {@link UpgradeDeclaration}.
     */
    public Builder upgrade(Id id, Supplier<? extends SkillUpgrade<?>> factory, List<Id> sources, Set<Id> fuses) {
      upgrades.add(new UpgradeDeclaration(id, factory, sources, fuses, MutationPrice.UPGRADED));
      return this;
    }

    /** As {@link #upgrade}, for an upgrade that hands the player a craftable tool; it is priced a little higher. */
    public Builder toolUpgrade(Id id, Supplier<? extends SkillUpgrade<?>> factory, List<Id> sources, Set<Id> fuses) {
      upgrades.add(new UpgradeDeclaration(id, factory, sources, fuses, MutationPrice.TOOL));
      return this;
    }

    /** Sets the skill's mutation sounds; required. */
    public Builder sounds(SoundPalette sounds) {
      this.sounds = Objects.requireNonNull(sounds, "sounds");
      return this;
    }

    /** Sets the colour of mutated tiles; without it the skill's own colour is used. */
    public Builder tint(Rgb tint) {
      this.tint = Objects.requireNonNull(tint, "tint");
      return this;
    }

    /**
     * Limits the skills the kit's skill merges with to {@code skills}; without it every skill is accepted. Calling it
     * again adds to the set.
     *
     * @throws IllegalArgumentException when no skill is named
     */
    public Builder partners(Id... skills) {
      if (skills.length == 0) {
        throw new IllegalArgumentException("Name at least one partner");
      }
      for (Id skill : skills) {
        partners.add(Objects.requireNonNull(skill, "skill"));
      }
      return this;
    }

    /**
     * The finished kit.
     *
     * @throws NullPointerException when no Fuel or no sounds were set
     */
    public MutationKit build() {
      return new MutationKit(this);
    }
  }
}
