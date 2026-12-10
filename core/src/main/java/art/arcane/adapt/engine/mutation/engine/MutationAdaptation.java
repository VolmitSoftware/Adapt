package art.arcane.adapt.engine.mutation.engine;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.MutationPrice;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.mutation.SkillPair;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.engine.adaptation.AdaptationHost;
import art.arcane.adapt.engine.mutation.MutatedSkill;
import art.arcane.adapt.engine.mutation.MutatedText;
import art.arcane.adapt.localization.AdaptLanguage;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.volmlib.util.format.Form;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * One of the three abilities a mutation owns, built by its {@link MutatedSkill} for a slot an addon registered a
 * signature for. It is learned on the mutated line, holds one power slot, and is inert for anyone who does not hold
 * its mutation. Its effect is the signature, which {@link MutationEngine} runs when the signature fires.
 */
public final class MutationAdaptation extends SimpleAdaptation<MutationAdaptation.Config> {
  private final MutatedSkill skill;
  private final MutationSlot slot;
  private final Signature<?> signature;

  public MutationAdaptation(MutatedSkill skill, MutationSlot slot, Signature<?> signature) {
    super(id(slot.pair(), slot.ability()));
    this.skill = skill;
    this.slot = slot;
    this.signature = signature;
    needs(signature.getPlatformNeeds().toArray(new PlatformNeed[0]));
    registerConfiguration(Config.class);
    AdaptationHost.of(this).useFixedConfig(Config.of(signature.price()));
    setIcon(signature.getIcon());
  }

  /** The id of a mutation's ability, such as {@code adapt:mutated/swords/adapt/herbalism/first}. */
  public static Id id(SkillPair pair, AbilitySlot ability) {
    return pair.child(new MutationSlot(pair, ability).adaptationKey());
  }

  public SkillPair getPair() {
    return skill.getPair();
  }

  public MutationSlot getSlot() {
    return slot;
  }

  public AbilitySlot getAbility() {
    return slot.ability();
  }

  /** The signature that is this ability's effect. */
  public Signature<?> getSignature() {
    return signature;
  }

  @Override
  protected String localizedName() {
    return AdaptLanguage.render(MutatedText.name(MutatedText.VIEWER, skill.parents(), slot.ability()));
  }

  @Override
  public String getDescription() {
    return AdaptLanguage.render(MutatedText.description(MutatedText.VIEWER, skill.parents(), slot.ability()));
  }

  @Override
  public String getUsage() {
    return AdaptLanguage.render(MutatedText.usage(MutatedText.VIEWER, skill.parents(), slot.ability()));
  }

  /** The enable switch, then the signature's own preferences, so their choices are set on the ability they run in. */
  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    Set<PlayerPreference<?>> preferences = new LinkedHashSet<>();
    preferences.add(CommonPreferences.ENABLED);
    preferences.addAll(signature.getPlayerPreferences());
    return List.copyOf(preferences);
  }

  /**
   * Passes the change to the signature. The signature applies its attribute modifiers under its own id, which the
   * skill line's unlearn cleanup (keyed by this ability's id) does not reach, so an unlearn removes them here.
   */
  @Override
  public void onLevelChanged(PlayerRef player, int level) {
    if (level <= 0) {
      AdaptAttributeService.get().removeAll(player, signature.getId().toString());
    }
    signature.onLevelChanged(player, level);
  }

  /**
   * Switching this ability or its page off gates the signature's runs here, not in the signature, so the modifiers it
   * keeps on the player come off here as they do on an unlearn.
   */
  @Override
  public void onPlayerPreferencesChanged(PlayerProfile profile) {
    PlayerRef player = profile.player();
    if (player != null && getActiveLevel(player) <= 0) {
      AdaptAttributeService.get().removeAll(player, signature.getId().toString());
    }
  }

    /** How long after a run this ability waits: its signature's cooldown. */
  public long getCooldownMillis(int level) {
    return signature.cooldownMillis(level);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, TextFormat.GREEN, "+ ", Form.pc(level / (double) getMaxLevel(), 0), Text.key("adapt.mutated.stat.strength"));
    signature.addSignatureStats(level, v);
    long cooldown = getCooldownMillis(level);
    if (cooldown > 0L) {
      statLore(v, TextFormat.YELLOW, "* ", Form.duration(cooldown, 1), Text.key("adapt.mutated.stat.cooldown"));
    }
  }

  /** Pricing from the signature's {@link Signature#price()}. */
  public static final class Config extends AdaptationConfig {
    static Config of(MutationPrice price) {
      Config config = new Config();
      config.baseCost = price.baseCost();
      config.initialCost = price.initialCost();
      config.costFactor = price.costFactor();
      config.maxLevel = price.maxLevel();
      return config;
    }
  }
}
