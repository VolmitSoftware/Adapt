package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.adaptation.sword.SwordBladeLore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The brew an axe carries for Steeped Edge and Drawn Venom: the coat kept on the axe item, the swing it costs, and the
 * effects a creature takes from it. Both abilities read and write the same coat, so a hit pays out once whichever of
 * them is held.
 */
final class EdgeCoat {
  static final DataKey<String> COAT = DataKey.adapt("steeped_coat", DataCodecs.STRING);
  private static final DataKey<String> LORE = DataKey.adapt("steeped_coat_lore", DataCodecs.STRING);
  private static final Id MAGIC = Id.minecraft("magic");
  private static final String FIELD = ";";
  private static final String ENTRY = ",";
  private static final String PART = "=";
  private static final long CARRY_TICKS = 600L;
  private static final Map<UUID, Object> LAST_SWING = new ConcurrentHashMap<>();
  private static final Map<UUID, Carry> CARRIED = new ConcurrentHashMap<>();
  private static final Set<String> PAID = ConcurrentHashMap.newKeySet();
  private static volatile long paidTick = -1L;

  private EdgeCoat() {
  }

  /** What the axe carries: swings left, the Instant Damage dealt per hit, and each effect with its length per hit. */
  record Coat(int hits, double instant, List<EffectInstance> effects) {
    Coat withHits(int left) {
      return new Coat(left, instant, effects);
    }
  }

  /** A thrown axe's coat, held while it flies. */
  private record Carry(UUID axe, Coat coat, long until) {
  }

  /** What every hit applies: the creature caps for players. */
  record Caps(int playerMaxAmplifier, int playerMaxApplyTicks) {
  }

  static @Nullable Coat read(@Nullable ItemRef axe) {
    if (axe == null || axe.isEmpty()) {
      return null;
    }
    String text = axe.data().get(COAT);
    if (text == null) {
      return null;
    }
    try {
      String[] fields = text.split(FIELD, -1);
      List<EffectInstance> effects = new ArrayList<>();
      if (!fields[2].isEmpty()) {
        for (String entry : fields[2].split(ENTRY)) {
          String[] part = entry.split(PART);
          effects.add(EffectInstance.of(Id.parse(part[0]), Integer.parseInt(part[2]), Integer.parseInt(part[1])));
        }
      }
      Coat coat = new Coat(Integer.parseInt(fields[0]), Double.parseDouble(fields[1]), List.copyOf(effects));
      return coat.hits() > 0 ? coat : null;
    } catch (RuntimeException error) {
      return null;
    }
  }

  /** Writes {@code coat} onto {@code axe}, or clears it when null or spent, with the swings left in its lore. */
  static void write(ItemRef axe, @Nullable Coat coat, String markKey) {
    if (coat == null || coat.hits() <= 0) {
      axe.data().remove(COAT);
      SwordBladeLore.replace(axe, LORE, null, null);
      return;
    }
    StringBuilder effects = new StringBuilder();
    for (EffectInstance effect : coat.effects()) {
      if (effects.length() > 0) {
        effects.append(ENTRY);
      }
      effects.append(effect.type()).append(PART).append(effect.amplifier()).append(PART).append(effect.durationTicks());
    }
    axe.data().set(COAT, coat.hits() + FIELD + coat.instant() + FIELD + effects);
    SwordBladeLore.replace(axe, LORE, null, TextFormat.GRAY + Text.key(markKey).with("swings", coat.hits()).resolve());
  }

  /** {@code base} with {@code added} merged in: the stronger and longer of each effect, the larger swing count. */
  static Coat merge(@Nullable Coat base, Coat added) {
    if (base == null) {
      return added;
    }
    List<EffectInstance> merged = new ArrayList<>(base.effects());
    for (EffectInstance effect : added.effects()) {
      int at = -1;
      for (int i = 0; i < merged.size(); i++) {
        if (merged.get(i).type().equals(effect.type())) {
          at = i;
        }
      }
      if (at < 0) {
        merged.add(effect);
        continue;
      }
      EffectInstance old = merged.get(at);
      merged.set(at, EffectInstance.of(effect.type(), Math.max(old.durationTicks(), effect.durationTicks()),
          Math.max(old.amplifier(), effect.amplifier())));
    }
    return new Coat(Math.max(base.hits(), added.hits()), Math.max(base.instant(), added.instant()), List.copyOf(merged));
  }

  /** Gives {@code target} every effect of the coat under the player caps, and deals its Instant Damage. */
  static int apply(PairAbility<?> gate, PlayerRef player, LivingRef target, Coat coat, Caps caps) {
    if (!target.isValid() || target.isDead() || target.uuid().equals(player.uuid()) || !TargetRules.harmable(gate, player, target)) {
      return 0;
    }
    boolean human = target instanceof PlayerRef;
    int given = 0;
    for (EffectInstance effect : coat.effects()) {
      int amplifier = human ? Math.min(effect.amplifier(), caps.playerMaxAmplifier()) : effect.amplifier();
      int ticks = human ? Math.min(effect.durationTicks(), caps.playerMaxApplyTicks()) : effect.durationTicks();
      EffectInstance current = target.effect(effect.type());
      if (current != null && (current.isInfinite() || current.amplifier() > amplifier
          || (current.amplifier() == amplifier && current.durationTicks() >= ticks))) {
        continue;
      }
      target.addEffect(EffectInstance.of(effect.type(), ticks, amplifier));
      given++;
    }
    if (coat.instant() > 0D) {
      target.damage(coat.instant(), MAGIC, player);
      given++;
    }
    return given;
  }

  /**
   * Hears the swings and throws that carry a coat. Both abilities call this; the second one to hear a swing finds it
   * already paid, so a hit costs one swing whichever of them applies it.
   */
  static void hook(PairAbility<?> owner, Caps caps, String markKey, PlayerLevel level, HitCue cue) {
    AxesKit.onCleave(owner, (PlayerRef player, SunderingCleave.Cleave swing) -> {
      if (level.of(player) <= 0 || LAST_SWING.get(player.uuid()) == swing.hit()) {
        return;
      }
      ItemRef axe = player.inventory().mainHand();
      Coat coat = read(axe);
      if (coat == null) {
        return;
      }
      LAST_SWING.put(player.uuid(), swing.hit());
      ItemRef spent = axe.copy();
      write(spent, coat.hits() > 1 ? coat.withHits(coat.hits() - 1) : null, markKey);
      player.inventory().setMainHand(spent);
      List<LivingRef> struck = new ArrayList<>();
      struck.add(swing.primary());
      struck.addAll(swing.arcTargets());
      for (LivingRef target : struck) {
        if (apply(owner, player, target, coat, caps) > 0) {
          cue.hit(player, target, coat);
        }
      }
    });
  }

  /** Hears Worldsplitter throws: a coated axe carries its coat through the throw, its smash and its return. */
  static Worldsplitter.ThrowHit hits(PairAbility<?> owner, Caps caps, PlayerLevel level, HitCue cue) {
    return (PlayerRef player, LivingRef target, Worldsplitter.Phase phase, boolean killed) -> {
      Carry carry = CARRIED.get(player.uuid());
      if (carry == null || level.of(player) <= 0 || AdaptApi.clock().tick() > carry.until()) {
        return;
      }
      if (!firstPayment(player, target, phase)) {
        return;
      }
      if (apply(owner, player, target, carry.coat(), caps) > 0) {
        cue.hit(player, target, carry.coat());
      }
    };
  }

  /** A throw leaving the hand with a coated axe takes one swing from the stamped axe and carries the coat. */
  static Worldsplitter.AxeThrownListener thrown(PairAbility<?> owner, String markKey, PlayerLevel level) {
    return (PlayerRef player, UUID axe, Vec3 direction, int slot) -> {
      Carry held = CARRIED.get(player.uuid());
      if (level.of(player) <= 0 || (held != null && held.axe().equals(axe))) {
        return;
      }
      DataKey<byte[]> stamp = DataKey.of(AxesKit.recoveryKey(axe), DataCodecs.BYTE_ARRAY);
      byte[] encoded = player.data().get(stamp);
      try {
        ItemRef stamped = encoded == null ? null : AdaptApi.platform().host().items().deserialize(encoded);
        Coat coat = read(stamped);
        if (coat == null) {
          AxesKit.Launched flying = AxesKit.justThrown(player);
          coat = flying == null ? null : read(flying.item());
        }
        if (coat == null) {
          return;
        }
        if (stamped != null) {
          write(stamped, coat.hits() > 1 ? coat.withHits(coat.hits() - 1) : null, markKey);
          player.data().set(stamp, AdaptApi.platform().host().items().serialize(stamped));
        }
        CARRIED.put(player.uuid(), new Carry(axe, coat, AdaptApi.clock().tick() + CARRY_TICKS));
      } catch (RuntimeException error) {
        AdaptApi.log().error("Steeped coat could not read a thrown axe", error);
      }
    };
  }

  /** Counts one payment per creature and phase per tick, so two abilities hearing the same hit apply it once. */
  private static boolean firstPayment(PlayerRef player, LivingRef target, Worldsplitter.Phase phase) {
    long now = AdaptApi.clock().tick();
    if (now != paidTick) {
      PAID.clear();
      paidTick = now;
    }
    return PAID.add(player.uuid() + ":" + target.uuid() + ":" + phase);
  }

  static void forget(UUID player) {
    LAST_SWING.remove(player);
    CARRIED.remove(player);
  }

  static void clear() {
    LAST_SWING.clear();
    CARRIED.clear();
    PAID.clear();
  }

  /** Draws what a coated hit puts on a creature. */
  @FunctionalInterface
  interface HitCue {
    void hit(PlayerRef player, LivingRef target, Coat coat);
  }

  /** The ability level of a player, 0 when they lack it. */
  @FunctionalInterface
  interface PlayerLevel {
    int of(PlayerRef player);
  }
}
