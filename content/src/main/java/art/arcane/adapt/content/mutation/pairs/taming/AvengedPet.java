package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.fx.SpeciesSounds;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.taming.upgraded.BloodBond;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedSuckerPunch;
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

import java.util.Map;
import java.util.UUID;

/** Taming leading Unarmed, third ability: when Last Breath saves one of your pets, your next bare hand hit is a Sucker Punch. */
public final class AvengedPet extends PairAbility<AvengedPet.Config> {
  private static final Id WOLF_AMBIENT = Id.minecraft("entity.wolf.ambient");
  private static final Id WOOL_HIT = Id.minecraft("block.wool.hit");
  private final Map<UUID, Long> chargedUntil = playerState();

  private Subscription saveHook = Subscription.NONE;

  public AvengedPet(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("blaze_rod"));
    requires(BloodBond.ID, UnarmedSuckerPunch.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "x" + Format.f(byLevel(getConfig().multiplierByLevel, level), 2), 1);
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
    if (getActiveLevel(owner) > 0 && PetEvents.level(UnarmedSuckerPunch.ID, owner) > 0) {
      fire(owner, null, pet.location(), false, pet);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || e.cause() != DamageCause.ENTITY_ATTACK || !(e.damager() instanceof PlayerRef player)
        || !player.inventory().mainHand().isEmpty()) {
      return;
    }
    Long until = chargedUntil.remove(player.uuid());
    if (until == null) {
      return;
    }
    HudStatus.clear(player.uuid(), this, HudGlyph.DURATION);
    int level = getActiveLevel(player);
    if (until >= System.currentTimeMillis() && level > 0) {
      e.setDamage(e.damage() * byLevel(getConfig().multiplierByLevel, level));
      cue(FxAnchors.contact(e.entity(), player.location()), new FxCue(TamingDeclarations.CUE_AVENGE_STRIKE,
              FxArgs.builder().vector("direction", player.location().direction()).build()),
          FxPriority.COMBAT, FxKind.AESTHETIC, player,
          (FxEmitter fallback) -> fallback.burst(Particles.CLOUD, 3, 0.15D).burst(Particles.CRIT, 4, 0.2D)
              .chord(Sounds.ENTITY_PLAYER_ATTACK_STRONG, 0.7F, 0.9F, WOOL_HIT, 0.4F, 1F));
    }
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    chargedUntil.remove(e.player().uuid());
    HudStatus.clear(e.player().uuid(), this, HudGlyph.DURATION);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef owner = use.player();
    long now = System.currentTimeMillis();
    chargedUntil.put(owner.uuid(), now + getConfig().windowMillis);
    HudStatus.duration(owner.uuid(), this, now, getConfig().windowMillis);
    LivingRef pet = context(LivingRef.class);
    Id call = pet == null ? WOLF_AMBIENT : SpeciesSounds.of(pet.type(), SpeciesSounds.Voice.AMBIENT).orElse(WOLF_AMBIENT);
    fx(owner, FxPriority.COMBAT, FxKind.AESTHETIC, owner).only(owner).sound(call, 0.3F, 0.9F);
    return Outcome.INSTANT;
  }

  @ConfigDescription("A Last Breath save on your pet charges your next bare hand hit as a Sucker Punch.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Damage multiplier of the charged punch at levels 1, 2 and 3.", impact = "Higher values hit harder.")
    double[] multiplierByLevel = {1.5D, 1.75D, 2D};
    @ConfigDoc(value = "How long the charge waits for your punch, in milliseconds.", impact = "Higher values give more time to land it.")
    long windowMillis = 5_000L;
  }
}
