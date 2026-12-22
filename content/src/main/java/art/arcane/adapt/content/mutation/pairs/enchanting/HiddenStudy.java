package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Enchanting leading Stealth, second ability: a mob you strike while sneaking and unseen, then kill soon after, pours
 * its experience into an enchanted book in your hands or hotbar.
 */
public final class HiddenStudy extends PairAbility<HiddenStudy.Config> {
  private static final int MAX_TRACKED = 1024;

  private final Map<UUID, Opener> openers = new ConcurrentHashMap<>();

  public HiddenStudy(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("black_candle"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().multiplierByLevel, level), 1), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = striker(e);
    if (player == null || !(e.entity() instanceof LivingRef victim) || victim instanceof PlayerRef
        || !player.isSneaking() || getActiveLevel(player) <= 0) {
      return;
    }
    StealthCore core = PairAbility.owned(StealthCore.ID, StealthCore.class);
    if (core == null || !core.isEnabled() || !core.unseenBy(player, victim)) {
      return;
    }
    if (openers.size() > MAX_TRACKED) {
      openers.clear();
    }
    openers.put(victim.uuid(), new Opener(player.uuid(), System.currentTimeMillis()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    Opener opener = openers.remove(e.entity().uuid());
    PlayerRef killer = e.killer();
    if (opener == null || killer == null || e.platformCancelled() || !opener.player().equals(killer.uuid())
        || System.currentTimeMillis() - opener.at() >= getConfig().openerWindowMillis || e.droppedExp() <= 0
        || getActiveLevel(killer) <= 0 || EnchantingPairKit.bookSlot(killer) < 0) {
      return;
    }
    Kill kill = new Kill(e.droppedExp(), e.entity().location());
    fire(killer, null, kill.where(), Mutations.farmed(killer, e.entity()), kill);
  }

  @Override
  public Outcome run(BlockUse use) {
    Kill kill = context(Kill.class);
    PlayerRef player = use.player();
    int slot = EnchantingPairKit.bookSlot(player);
    if (kill == null || slot < 0) {
      return Outcome.MISSED;
    }
    int gain = (int) Math.round(kill.experience() * getConfig().chargePerExperience * byLevel(getConfig().multiplierByLevel, use.level()));
    if (!EnchantingPairKit.chargeSlot(player, slot, Math.max(1, gain))) {
      return Outcome.MISSED;
    }
    EnchantingPairKit.feedBook(this, EnchantingDeclarations.CUE_FEED, kill.where().add(0, 0.6D, 0), player, slot, AdaptParticles.SHADE, AdaptParticles.SHADE, null, EnchantingCues.FEED_LIFT, EnchantingPairKit.NO_EXTRA,
        (FxEmitter fx) -> fx.particle(Particles.SMOKE, 3, 0, 0, 0, 0.2D, 0.01D));
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    UUID player = e.player().uuid();
    openers.values().removeIf((Opener opener) -> opener.player().equals(player));
  }

  /** The player who struck: directly, or by a projectile they shot. */
  private static @Nullable PlayerRef striker(EntityDamageByEntityEvent e) {
    if (e.damager() instanceof PlayerRef player) {
      return player;
    }
    return e.damager() instanceof ProjectileRef projectile && projectile.shooter() instanceof PlayerRef shooter ? shooter : null;
  }

  private record Opener(UUID player, long at) {
  }

  private record Kill(int experience, Loc where) {
  }

  @ConfigDescription("Mobs you strike unseen while sneaking and then kill charge an enchanted book in your hands or hotbar with their experience.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Charge each point of experience gives before the level multiplier; 120 charge raises one enchantment a level.", impact = "Higher values fill books faster.")
    double chargePerExperience = 1D;
    @ConfigDoc(value = "Multiplier on the experience of a hidden kill at levels 1, 2 and 3.", impact = "Higher values fill books faster.")
    double[] multiplierByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Milliseconds after an unseen strike in which the kill still counts.", impact = "Higher values allow longer fights after the opener.")
    long openerWindowMillis = 4_000L;
  }
}
