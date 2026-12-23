package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungerShield;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.IronStomach;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Comet;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Lancer;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Herbalism leading Kinetics, third ability: damage Iron Stomach absorbs is stored as force, and your next mace or
 * spear hit within the window adds a share of it as bonus damage. The store lapses when no hit feeds it in time.
 */
public final class CoiledGut extends PairAbility<CoiledGut.Config> {
  static final String CUE = "coiled_gut";
  static final String STORE_CUE = "coiled_gut_store";
  private static final Id MACE_SOUND = Id.minecraft("item.mace.smash_ground_heavy");
  private static final Id SPEAR_SOUND = Id.minecraft("item.trident.hit");
  private final Map<UUID, Store> stores = playerState();
  private final Map<UUID, FxAttach> coils = playerState();
  private Subscription absorb = Subscription.NONE;

  public CoiledGut(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("rabbit_stew"));
    requires(IronStomach.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().capByLevel, level), 0), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    absorb = HerbalismHungerShield.onAbsorb(
        (PlayerRef player, EntityDamageEvent hit, double absorbed, double incoming) -> store(player, absorbed));
  }

  @Override
  public void unregister() {
    absorb.cancel();
    for (FxAttach coil : coils.values()) {
      coil.end();
    }
    coils.clear();
    stores.clear();
    super.unregister();
  }

  private void store(PlayerRef player, double absorbed) {
    int level = getActiveLevel(player);
    if (absorbed <= 0D || level <= 0 || !usable() || !requirementsMet(player)) {
      return;
    }
    Store before = live(player);
    Store now = new Store((before == null ? 0D : before.amount()) + absorbed, AdaptApi.clock().millis());
    stores.put(player.uuid(), now);
    showStore(player, level, now.amount());
    AdaptApi.scheduler().runEntity(player, () -> {
      if (live(player) == null) {
        lapse(player);
      }
    }, getConfig().windowMillis / 50L + 1L);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof PlayerRef player) || e.cause() != DamageCause.ENTITY_ATTACK
        || !(e.entity() instanceof LivingRef target) || AbilityDamage.dealing() || e.damage() <= 0D
        || live(player) == null || !momentumWeapon(player) || !TargetRules.harmable(this, player, target)) {
      return;
    }
    fire(player, target, target.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    PlayerRef player = use.player();
    Store store = live(player);
    if (e == null || store == null || !(e.entity() instanceof LivingRef target)) {
      return Outcome.MISSED;
    }
    double cap = byLevel(getConfig().capByLevel, use.level());
    double bonus = Math.min(cap, store.amount() * byLevel(getConfig().shareByLevel, use.level()));
    e.setDamage(e.damage() + bonus);
    stores.remove(player.uuid());
    lapse(player);
    addStat(player, "herbalism.coiled-gut.released", bonus);
    release(player, target, bonus / Math.max(1D, cap));
    return Outcome.QUIET;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    forget(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerChangedWorldEvent e) {
    forget(e.player());
  }

  private void forget(PlayerRef player) {
    stores.remove(player.uuid());
    lapse(player);
  }

  private @Nullable Store live(PlayerRef player) {
    Store store = stores.get(player.uuid());
    if (store != null && AdaptApi.clock().millis() - store.at() > getConfig().windowMillis) {
      stores.remove(player.uuid(), store);
      return null;
    }
    return store;
  }

  /** A mace with Comet, or a spear with Lancer. */
  private static boolean momentumWeapon(PlayerRef player) {
    ItemRef hand = player.inventory().mainHand();
    if (HerbalismMomentum.mace(hand)) {
      return HerbalismParts.level(Comet.ID, player) > 0;
    }
    return HerbalismMomentum.spear(hand) && HerbalismParts.level(Lancer.ID, player) > 0;
  }

  /** A coil at the waist, wound tighter as the store nears what it can release, and a HUD meter for the owner. */
  private void showStore(PlayerRef player, int level, double amount) {
    double cap = byLevel(getConfig().capByLevel, level);
    double share = byLevel(getConfig().shareByLevel, level);
    double fill = Math.max(0D, Math.min(1D, amount * share / Math.max(1D, cap)));
    FxArgs args = FxArgs.builder().number("fill", fill).build();
    FxAttach coil = coils.get(player.uuid());
    if (coil == null) {
      coil = Fx.attachForClients(this, player, new FxCue(HerbalismFidelity.cueId(STORE_CUE), args), FxKind.AESTHETIC, player);
      coils.put(player.uuid(), coil);
    } else {
      coil.update(args);
    }
    int pips = getConfig().meterPips;
    HudStatus.charges(player.uuid(), this, (int) Math.ceil(fill * pips), pips);
  }

  private void lapse(PlayerRef player) {
    FxAttach coil = coils.remove(player.uuid());
    if (coil != null) {
      coil.end();
    }
    HudStatus.clear(player.uuid(), this, HudGlyph.CHARGES);
  }

  private void release(PlayerRef player, LivingRef target, double strength) {
    boolean mace = HerbalismMomentum.mace(player.inventory().mainHand());
    Loc contact = FxAnchors.contact(target, player.location());
    Vec3 direction = HerbalismMomentum.flat(target.location().position().subtract(player.location().position()));
    FxArgs args = FxArgs.builder().vector("direction", direction).flag("mace", mace).number("strength", strength).build();
    HerbalismFidelity.cue(this, contact, CUE, args, FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .particle(Particles.COMPOSTER, 3 + (int) Math.round(strength * 4D), 0D, 0D, 0D, 0.3D, 0.05D)
            .particle(Particles.CRIT, 4, 0D, 0D, 0D, 0.2D, 0.2D)
            .sound(mace ? MACE_SOUND : SPEAR_SOUND, 0.9F, mace ? 0.9F : 0.8F));
  }

  private record Store(double amount, long at) {
  }

  @ConfigDescription("Damage Iron Stomach absorbs is stored as force; your next mace or spear hit within the window lets it go.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the stored damage a release adds at levels 1, 2 and 3.", impact = "Higher values hit back harder.")
    double[] shareByLevel = {0.8D, 1.0D, 1.2D};
    @ConfigDoc(value = "Most bonus damage one release adds at levels 1, 2 and 3.", impact = "Higher values let a long fight pay off in one blow.")
    double[] capByLevel = {10D, 15D, 20D};
    @ConfigDoc(value = "How long stored force waits for the next absorbed hit or a release, in milliseconds.", impact = "Higher values keep the store through longer pauses.")
    long windowMillis = 5_000L;
    @ConfigDoc(value = "Pips of the HUD meter that shows the store.", impact = "Higher values show the store in finer steps.")
    int meterPips = 10;
  }
}
