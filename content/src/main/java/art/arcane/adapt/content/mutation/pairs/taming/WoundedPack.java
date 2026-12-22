package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.adaptation.taming.upgraded.BloodBond;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import java.util.Map;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

/** Taming leading Hunter, third ability: when Last Breath saves one of your pets, Adrenaline fires as if you were at half health. */
public final class WoundedPack extends PairAbility<WoundedPack.Config> {
  private static final Rgb PULSE = Rgb.of(0x8A1E1E);
  private final Map<UUID, Long> frenzyUntil = playerState();

  private Subscription saveHook = Subscription.NONE;

  public WoundedPack(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("redstone"));
    requires(BloodBond.ID, BloodFrenzy.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().millisByLevel, level), 0), 1);
  }

  @Override
  protected void onRuntimeActivated() {
    saveHook = BloodBond.onLastStand(this::onSave);
  }

  @Override
  public void unregister() {
    saveHook.cancel();
    super.unregister();
  }

  private void onSave(PlayerRef owner, MobRef pet) {
    if (getActiveLevel(owner) > 0 && frenzy(owner) != null) {
      fire(owner, null, pet.location(), false, pet);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || e.cause() != DamageCause.ENTITY_ATTACK || !(e.damager() instanceof PlayerRef player)) {
      return;
    }
    Long until = frenzyUntil.get(player.uuid());
    BloodFrenzy frenzy = until == null || until < System.currentTimeMillis() ? null : frenzy(player);
    if (frenzy != null) {
      e.setDamage(e.damage() * frenzy.getScale(frenzy.getActiveLevel(player), getConfig().healthShare));
    }
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    frenzyUntil.remove(e.player().uuid());
    HudStatus.clear(e.player().uuid(), this, HudGlyph.DURATION);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    long now = System.currentTimeMillis();
    long millis = byLevel(getConfig().millisByLevel, use.level());
    frenzyUntil.put(player.uuid(), now + millis);
    HudStatus.duration(player.uuid(), this, now, millis);
    LivingRef pet = context(LivingRef.class);
    if (pet != null) {
      AdaptApi.scheduler().runEntity(pet, () -> pulse(pet, player), 2L);
    }
    return Outcome.INSTANT;
  }

  /** The pulse along the leash from the recalled pet to its owner's side. */
  private void pulse(LivingRef pet, PlayerRef owner) {
    if (!pet.isValid() || pet.isDead() || !owner.isOnline()) {
      return;
    }
    Loc base = pet.location();
    Loc hip = owner.location().add(0, 0.9D, 0);
    GuardFx.cue(this, pet, TamingDeclarations.CUE_RED_PULSE, FxArgs.builder().entity("to", owner.uuid()).build(),
        FxPriority.COMBAT, owner, (FxEmitter fallback) -> {
          fallback.particle(Particles.DAMAGE_INDICATOR, 3, 0D, pet.height() * 0.8D, 0D, 0.3D, 0D);
          if (hip.sameWorld(base)) {
            fallback.particle(Particles.dust(PULSE, 1F), 3, hip.x() - base.x(), hip.y() - base.y(), hip.z() - base.z(), 0.15D, 0D);
          }
        });
  }

  private static @Nullable BloodFrenzy frenzy(PlayerRef player) {
    BloodFrenzy frenzy = PairAbility.owned(BloodFrenzy.ID, BloodFrenzy.class);
    return frenzy != null && frenzy.isEnabled() && frenzy.getActiveLevel(player) > 0 ? frenzy : null;
  }

  @ConfigDescription("A Last Breath save on your pet sets off your Adrenaline as if you were at half health.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the Adrenaline lasts at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep the boost longer.")
    long[] millisByLevel = {6_000L, 8_000L, 10_000L};
    @ConfigDoc(value = "Health share the Adrenaline counts you at.", impact = "Lower values give a bigger boost.")
    double healthShare = 0.5D;
  }
}
