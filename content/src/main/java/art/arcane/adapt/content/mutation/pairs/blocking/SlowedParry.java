package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.ChronosBind;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.TimePort;
import art.arcane.adapt.content.adaptation.chronos.ChronosAberrantTouch;
import art.arcane.adapt.content.adaptation.chronos.ChronosRoot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Blocking leading Chronos, second ability: a melee parry lays Aberrant Touch's slowness on the attacker, several
 * stacks at once, and an attacker parried often enough is rooted where it stands.
 */
public final class SlowedParry extends ShieldAbility<SlowedParry.Config> {
  private static final double SLOW_PER_AMPLIFIER = 0.5D;
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private final Map<UUID, Long> lastParried = new ConcurrentHashMap<>();
  private final Map<UUID, Integer> stacks = new ConcurrentHashMap<>();

  public SlowedParry(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("soul_lantern"), Hook.PARRY);
  }

  @Override
  public void unregister() {
    lastParried.clear();
    stacks.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().stacksPerParryByLevel, level), 0), 1);
    statLore(v, Format.f(getConfig().rootAtStacks, 0), 2);
  }

  @Override
  protected void onParry(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (attacker != null && !(hit.damager() instanceof ProjectileRef)) {
      fire(defender, attacker, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef attacker = use.target();
    if (attacker == null || !attacker.isValid() || attacker.isDead() || !canDamageTarget(use.player(), attacker)) {
      return Outcome.MISSED;
    }
    long now = System.currentTimeMillis();
    Long last = lastParried.put(attacker.uuid(), now);
    int held = last == null || now - last > getConfig().stackResetMillis ? 0 : stacks.getOrDefault(attacker.uuid(), 0);
    int added = byLevel(getConfig().stacksPerParryByLevel, use.level());
    int total = held + added;
    EffectInstance existing = attacker.effect(SLOWNESS);
    int amplifier = Math.min(getConfig().maxAmplifier, (existing == null ? -1 : existing.amplifier()) + added);
    TimePort time = TimePort.current();
    boolean scaled = total < getConfig().rootAtStacks
        && time.scale(attacker, 1D / (1D + Math.max(0, amplifier + 1) * SLOW_PER_AMPLIFIER), getConfig().slowTicks);
    if (!scaled) {
      attacker.addEffect(EffectInstance.of(SLOWNESS, getConfig().slowTicks, Math.max(0, amplifier)).withAmbient(true));
    }
    if (total >= getConfig().rootAtStacks) {
      if (!time.scale(attacker, 0D, getConfig().rootTicks)) {
        ChronosRoot.root(attacker, getConfig().rootTicks, getConfig().rootAmplifier);
      }
      ChronosAberrantTouch.rootFx(this, attacker, ChronosBind.SLOWED_PARRY, use.player());
      stacks.remove(attacker.uuid());
    } else {
      stacks.put(attacker.uuid(), total);
    }
    if (lastParried.size() > getConfig().maxTracked) {
      lastParried.entrySet().removeIf((Map.Entry<UUID, Long> entry) -> now - entry.getValue() > getConfig().stackResetMillis);
      stacks.keySet().retainAll(lastParried.keySet());
    }
    return Outcome.lasting(attacker, getConfig().slowTicks);
  }

  @ConfigDescription("A melee parry lays several stacks of Aberrant Touch on the attacker; enough stacks root it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Aberrant Touch stacks one parry lays at levels 1, 2 and 3.", impact = "Higher values root attackers sooner.")
    int[] stacksPerParryByLevel = {2, 3, 4};
    @ConfigDoc(value = "Stacks at which the attacker is rooted, as Aberrant Touch roots.", impact = "Lower values root sooner.")
    int rootAtStacks = 5;
    @ConfigDoc(value = "Time after a parry before the attacker's stacks fade, in milliseconds.", impact = "Higher values let stacks build across slower fights.")
    long stackResetMillis = 4_000L;
    @ConfigDoc(value = "Ticks the slowness lasts.", impact = "Higher values keep the attacker slow longer.")
    int slowTicks = 80;
    @ConfigDoc(value = "Highest slowness amplifier the parries reach.", impact = "Higher values slow harder.")
    int maxAmplifier = 3;
    @ConfigDoc(value = "Ticks a rooted attacker is held.", impact = "Higher values hold it longer.")
    int rootTicks = 20;
    @ConfigDoc(value = "Root strength as a slowness amplifier.", impact = "Higher values hold it more firmly.")
    int rootAmplifier = 10;
    @ConfigDoc(value = "Most attackers tracked before old ones are forgotten.", impact = "Caps memory in long fights.")
    int maxTracked = 256;
  }
}
