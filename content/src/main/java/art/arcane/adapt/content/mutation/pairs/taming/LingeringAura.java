package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.adaptation.taming.upgraded.Alpha;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Taming leading Chronos, third ability: Pack Leader Aura's Speed and Regeneration stay on your pets for a while after
 * they leave its radius.
 */
public final class LingeringAura extends PairAbility<LingeringAura.Config> {
  private static final Id SPEED = Id.minecraft("speed");
  private static final Id REGENERATION = Id.minecraft("regeneration");
  private final Map<UUID, Map<UUID, LivingRef>> inside = playerState();
  private final Map<UUID, Linger> lingering = new ConcurrentHashMap<>();

  public LingeringAura(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("glowstone_dust"));
    requires(Alpha.ID);
    setInterval(1000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().lingerTicksByLevel, level) * 50D, 0), 1);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> fire(player, null, player.location(), false));
      }
    }
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    inside.remove(e.player().uuid());
    UUID owner = e.player().uuid();
    for (Map.Entry<UUID, Linger> entry : lingering.entrySet()) {
      if (owner.equals(entry.getValue().owner) && lingering.remove(entry.getKey(), entry.getValue())) {
        entry.getValue().hand.end();
      }
    }
  }

  @Override
  public void unregister() {
    for (Linger linger : lingering.values()) {
      linger.hand.end();
    }
    lingering.clear();
    super.unregister();
  }

  /** Turns each of the owner's lingering pets' clock hands toward twelve and ends the ones whose buff has run out. */
  private void tickHands(UUID owner, long now) {
    for (Map.Entry<UUID, Linger> entry : lingering.entrySet()) {
      Linger linger = entry.getValue();
      if (!owner.equals(linger.owner)) {
        continue;
      }
      double share = Math.max(0D, linger.until - now) / (double) linger.millis;
      if (share <= 0D || !linger.pet.isValid() || linger.pet.isDead()) {
        if (lingering.remove(entry.getKey(), linger)) {
          linger.hand.end();
          if (linger.pet.isValid()) {
            sfx(linger.pet.location(), Sounds.BLOCK_LEVER_CLICK, 0.35F, 1.2F, FxKind.AESTHETIC, null);
          }
        }
      } else {
        linger.hand.update(handArgs(share));
      }
    }
  }

  /** Starts or restarts the clock hand on a pet that has just left the aura with its buff in full. */
  private void linger(PlayerRef owner, LivingRef pet, long now, long millis) {
    Linger before = lingering.get(pet.uuid());
    if (before != null && before.hand.active()) {
      before.until = now + millis;
      before.millis = millis;
      before.hand.update(handArgs(1D));
      return;
    }
    FxAttach hand = Fx.attach(this, pet, new FxCue(TamingDeclarations.CUE_LINGER_HAND, handArgs(1D)), FxKind.AESTHETIC, owner);
    lingering.put(pet.uuid(), new Linger(pet, owner.uuid(), hand, now + millis, millis));
    if (!hand.active()) {
      fx(pet, FxPriority.AMBIENT, FxKind.AESTHETIC, owner).particle(TamingLooks.sand(), 2, 0D, 0.05D, 0D, 0.15D, 0D);
    }
  }

  private static FxArgs handArgs(double share) {
    return FxArgs.builder().number("share", share).build();
  }

  /** The hand currently shown on {@code pet}, or {@link FxAttach#NONE}. */
  FxAttach hand(LivingRef pet) {
    Linger linger = lingering.get(pet.uuid());
    return linger == null ? FxAttach.NONE : linger.hand;
  }

  private static final class Linger {
    private final LivingRef pet;
    private final UUID owner;
    private final FxAttach hand;
    private volatile long until;
    private volatile long millis;

    private Linger(LivingRef pet, UUID owner, FxAttach hand, long until, long millis) {
      this.pet = pet;
      this.owner = owner;
      this.hand = hand;
      this.until = until;
      this.millis = millis;
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    long clock = System.currentTimeMillis();
    tickHands(player.uuid(), clock);
    Alpha alpha = PairAbility.owned(Alpha.ID, Alpha.class);
    int alphaLevel = alpha == null || !alpha.isEnabled() ? 0 : alpha.getActiveLevel(player);
    if (alphaLevel <= 0) {
      inside.remove(player.uuid());
      return Outcome.MISSED;
    }
    double radius = alpha.getAuraRadius(alphaLevel);
    List<LivingRef> near = TamePets.near(player, radius);
    Map<UUID, LivingRef> now = new HashMap<>();
    for (LivingRef pet : near) {
      if (pet.location().distanceSquared(player.location()) <= radius * radius) {
        now.put(pet.uuid(), pet);
      }
    }
    Map<UUID, LivingRef> before = inside.put(player.uuid(), now);
    if (before == null) {
      return Outcome.MISSED;
    }
    int ticks = byLevel(getConfig().lingerTicksByLevel, use.level());
    int amplifier = alpha.getAuraAmplifier(alphaLevel);
    int lingered = 0;
    for (Map.Entry<UUID, LivingRef> left : before.entrySet()) {
      LivingRef pet = left.getValue();
      if (!now.containsKey(left.getKey()) && pet.isValid() && !pet.isDead()) {
        linger(player, pet, clock, ticks * 50L);
        AdaptApi.scheduler().runEntity(pet, () -> {
          pet.addEffect(EffectInstance.of(SPEED, ticks, amplifier));
          pet.addEffect(EffectInstance.of(REGENERATION, ticks, amplifier));
        });
        lingered++;
      }
    }
    return lingered > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  @ConfigDescription("Pack Leader Aura's Speed and Regeneration stay on pets after they leave it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks the aura's effects linger at levels 1, 2 and 3.", impact = "Higher values keep pets buffed longer.")
    int[] lingerTicksByLevel = {300, 600, 1200};
  }
}
