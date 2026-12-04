package art.arcane.adapt.content.adaptation.kinetics;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.content.adaptation.kinetics.motion.KineticsMotionIds;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

public class KineticsQuakeGuard extends SimpleAdaptation<KineticsQuakeGuard.Config> {
  public static final Id ID = Id.adapt("kinetics/quake_guard");
  private static final String SLOT_KB = "quake-kb";
  private static final String SLOT_TOUGH = "quake-tough";
  private static final String SLOT_FALL = "quake-fall";

  private final Map<UUID, Long> braceUntil = playerState();

  public KineticsQuakeGuard() {
    super(ID);
    needs(PlatformNeed.item("mace"));
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("polished_deepslate"));
    setInterval(9999);
  }

  @Override
  public void onPlayerPreferencesChanged(PlayerProfile player) {
    AdaptAttributeService.get().removeAll(player.player(), getId().toString());
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.pc(getKbResist(level), 0), 1);
    statLore(v, Format.f(getToughness(level), 1), 2);
    statLore(v, Format.f(getSafeFall(level), 1), 3);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(EntityAttemptSmashAttackEvent e) {
    if (!(e.entity() instanceof PlayerRef p)) {
      return;
    }

    if (!smashLands(e.originalResult(), e.result())) {
      return;
    }

    int level = getActiveLevel(p);
    if (level <= 0) {
      return;
    }

    long braceTicks = getBraceTicks(level);
    if (masterworked(p)) {
      long now = System.currentTimeMillis();
      Long until = braceUntil.get(p.uuid());
      braceTicks = chainedBraceTicks(until == null ? 0L : Math.max(0L, (until - now) / 50L), braceTicks);
      braceUntil.put(p.uuid(), now + (braceTicks * 50L));
    }
    cue(p, FxCue.of(KineticsMotionIds.CUE_BRACE), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> {
    });
    AdaptAttributeService attributes = AdaptAttributeService.get();
    if (p.hasAttribute(Attributes.KNOCKBACK_RESISTANCE)) {
      attributes.applyTimed(p, getId().toString(), SLOT_KB, Attributes.KNOCKBACK_RESISTANCE, getKbResist(level), AttributeOperation.ADD_VALUE, braceTicks);
    }
    if (p.hasAttribute(Attributes.ARMOR_TOUGHNESS)) {
      attributes.applyTimed(p, getId().toString(), SLOT_TOUGH, Attributes.ARMOR_TOUGHNESS, getToughness(level), AttributeOperation.ADD_VALUE, braceTicks);
    }
    if (p.hasAttribute(Attributes.SAFE_FALL_DISTANCE)) {
      attributes.applyTimed(p, getId().toString(), SLOT_FALL, Attributes.SAFE_FALL_DISTANCE, getSafeFall(level), AttributeOperation.ADD_VALUE, braceTicks);
    }
  }

  @Override
  public void onMasterworkChanged(PlayerRef player, boolean masterworked) {
    braceUntil.remove(player.uuid());
  }

  /** Masterwork: a smash during the brace adds a full brace to what is left, never past twice one brace. */
  static long chainedBraceTicks(long remainingTicks, long braceTicks) {
    return Math.min(Math.max(0L, remainingTicks) + braceTicks, braceTicks * 2L);
  }

  static boolean smashLands(boolean originalResult, UseResult result) {
    return switch (result) {
      case ALLOW -> true;
      case DENY -> false;
      case DEFAULT -> originalResult;
    };
  }

  public double getKbResist(int level) {
    return Math.min(1D, getConfig().kbResistBase + (getLevelPercent(level) * getConfig().kbResistFactor));
  }

  public double getToughness(int level) {
    return getConfig().toughnessBase + (getLevelPercent(level) * getConfig().toughnessFactor);
  }

  private double getSafeFall(int level) {
    return getConfig().safeFallBase + (getLevelPercent(level) * getConfig().safeFallFactor);
  }

  public long getBraceTicks(int level) {
    return braceTicks(getConfig().braceTicksBase, getConfig().braceTicksFactor, getLevelPercent(level));
  }

  static long braceTicks(double base, double factor, double levelPercent) {
    return Math.max(1L, Math.round(base + (levelPercent * factor)));
  }

  @ConfigDescription("Landing a smash braces you: knockback resistance, toughness, and safe footing for a moment.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Knockback resistance granted at level 0 progression after landing a smash.", impact = "Higher values make low-level players harder to push around while braced.")
    double kbResistBase = 0.3;
    @ConfigDoc(value = "Additional knockback resistance granted at maximum level progression.", impact = "Higher values make max-level players harder to push around while braced.")
    double kbResistFactor = 0.5;
    @ConfigDoc(value = "Armor toughness granted at level 0 progression after landing a smash.", impact = "Higher values reduce incoming damage more for low-level players while braced.")
    double toughnessBase = 2;
    @ConfigDoc(value = "Additional armor toughness granted at maximum level progression.", impact = "Higher values reduce incoming damage more for max-level players while braced.")
    double toughnessFactor = 4;
    @ConfigDoc(value = "Safe fall distance in blocks granted at level 0 progression after landing a smash.", impact = "Higher values absorb more fall damage for low-level players while braced.")
    double safeFallBase = 2;
    @ConfigDoc(value = "Additional safe fall distance in blocks granted at maximum level progression.", impact = "Higher values absorb more fall damage for max-level players while braced.")
    double safeFallFactor = 4;
    @ConfigDoc(value = "Duration in ticks of the brace at level 0 progression.", impact = "Higher values keep the post-smash protections active longer for low-level players.")
    double braceTicksBase = 40;
    @ConfigDoc(value = "Additional brace duration in ticks at maximum level progression.", impact = "Higher values keep the post-smash protections active longer for max-level players.")
    double braceTicksFactor = 40;

    public Config() {
      baseCost = 2;
      costFactor = 0.5;
      maxLevel = 5;
      initialCost = 1;
    }
  }
}
