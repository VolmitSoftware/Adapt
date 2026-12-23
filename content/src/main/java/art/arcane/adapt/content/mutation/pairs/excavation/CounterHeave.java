package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ContentIds;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.excavation.Slams;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Landshaper;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.mutation.pairs.blocking.ShieldAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Excavation leading Blocking, first ability: every hit a raised shield blocks on natural ground banks a Brace. A
 * perfect guard, or lowering the shield with a full bank, fires Landshaper's slam from the player's feet at the
 * attacker, harder and longer for each Brace spent, without using the slam's own cooldown.
 */
public final class CounterHeave extends ShieldAbility<CounterHeave.Config> {
  private static final String ROUTE = "excavation/counter_heave";
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id WEAKNESS = Id.minecraft("weakness");
  private static final long DECAY_STEP_TICKS = 20L;
  private final Map<UUID, Bank> banks = new ConcurrentHashMap<>();
  private final ThreadLocal<List<LivingRef>> collecting = new ThreadLocal<>();

  /** One player's Braces, the last attacker that fed them and the ticks since the last hit. */
  private static final class Bank {
    private int braces;
    private long idleTicks;
    private boolean decaying;
    private @Nullable LivingRef last;
  }

  /** What a release carries into {@link #run}: who it fires at. */
  private record Release(LivingRef attacker) {
  }

  public CounterHeave(MutationSlot slot) {
    super(slot, Config.class, ContentIds.itemOr(Id.minecraft("mace"), Id.minecraft("anvil")), Hook.BLOCK, Hook.PARRY);
    requires(Landshaper.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().braceCapByLevel, level), 1);
    statLore(v, Format.pc(getConfig().damagePerBrace, 0), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    Slams.route(ROUTE, this::slammed);
  }

  @Override
  public void unregister() {
    banks.clear();
    super.unregister();
  }

  @Override
  protected void onBlocked(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    bank(defender, attacker);
  }

  @Override
  protected void onParry(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    bank(defender, attacker);
    if (attacker != null && Footing.natural(defender)) {
      release(defender, attacker, Mutations.farmed(defender, attacker));
    }
  }

  @Override
  protected void onLowered(PlayerRef defender) {
    Bank bank = banks.get(defender.uuid());
    int level = getActiveLevel(defender);
    if (bank != null && level > 0 && bank.braces >= byLevel(getConfig().braceCapByLevel, level) && bank.last != null
        && bank.last.isValid() && !bank.last.isDead()) {
      release(defender, bank.last, false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    banks.remove(e.player().uuid());
  }

  /** Banks one Brace for a hit a raised shield blocked; false when the hit is not one that counts. */
  private boolean bank(PlayerRef defender, @Nullable LivingRef attacker) {
    int level = getActiveLevel(defender);
    if (level <= 0 || attacker == null || attacker.uuid().equals(defender.uuid()) || !Footing.natural(defender)
        || Mutations.farmed(defender, attacker)) {
      return false;
    }
    Bank bank = banks.computeIfAbsent(defender.uuid(), (UUID id) -> new Bank());
    bank.braces = Math.min(byLevel(getConfig().braceCapByLevel, level), bank.braces + 1);
    bank.idleTicks = 0L;
    bank.last = attacker;
    int braces = bank.braces;
    if (!bank.decaying) {
      bank.decaying = true;
      schedule(defender);
    }
    ExcavationFidelity.cue(this, defender, "counter_heave", FxArgs.builder().flag("bank", true).integer("braces", braces)
            .id("block", Footing.under(defender).type()).build(), FxPriority.COMBAT, FxKind.AESTHETIC, defender,
        (FxEmitter fx) -> fx.particle(Particles.blockCrack(Footing.under(defender).state()), 3 * braces, 0D, 0.1D, 0D, 0.5D,
            0.05D).sound(Sounds.BLOCK_GRAVEL_BREAK, 0.6F, 0.8F));
    return true;
  }

  private void schedule(PlayerRef player) {
    if (!AdaptApi.scheduler().runEntity(player, () -> decay(player), DECAY_STEP_TICKS)) {
      banks.remove(player.uuid());
    }
  }

  /** One decay step: a Brace is lost for each {@code decayMillis} since the last blocked hit. */
  private void decay(PlayerRef player) {
    Bank bank = banks.get(player.uuid());
    if (bank == null) {
      return;
    }
    bank.idleTicks += DECAY_STEP_TICKS;
    if (bank.idleTicks >= getConfig().decayMillis / 50L) {
      bank.idleTicks = 0L;
      bank.braces--;
    }
    if (bank.braces <= 0 || getActiveLevel(player) <= 0) {
      banks.remove(player.uuid());
      return;
    }
    schedule(player);
  }

  private void release(PlayerRef player, LivingRef attacker, boolean farmed) {
    fire(player, attacker, attacker.location(), farmed, new Release(attacker));
  }

  private void slammed(Slams.Slam slam) {
    List<LivingRef> sink = collecting.get();
    if (sink != null) {
      sink.addAll(slam.hit());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Release release = context(Release.class);
    Landshaper landshaper = owned(Landshaper.ID, Landshaper.class);
    PlayerRef player = use.player();
    if (release == null || landshaper == null) {
      return Outcome.MISSED;
    }
    LivingRef attacker = release.attacker();
    Loc feet = player.location();
    if (!attacker.isValid() || attacker.isDead() || !attacker.world().equals(player.world())) {
      return Outcome.MISSED;
    }
    Bank bank = banks.get(player.uuid());
    int braces = bank == null ? 0 : bank.braces;
    boolean full = braces > 0 && braces >= byLevel(getConfig().braceCapByLevel, use.level());
    Vec3 direction = attacker.location().position().subtract(feet.position()).withY(0D);
    if (direction.lengthSquared() < 1.0E-4D) {
      direction = Vec3.fromRotation(feet.yaw(), 0F);
    }
    Vec3 heading = direction.normalize();
    int length = getConfig().baseLength + (getConfig().lengthPerBrace * braces);
    List<LivingRef> hit = new ArrayList<>();
    collecting.set(hit);
    boolean fired;
    try {
      fired = landshaper.slamFrom(player, feet, heading, length, 1D + (getConfig().damagePerBrace * braces), true);
    } finally {
      collecting.remove();
    }
    if (!fired) {
      return Outcome.MISSED;
    }
    banks.remove(player.uuid());
    BlockingShields.wear(this, player, getConfig().shieldDurability);
    if (full) {
      for (LivingRef target : hit) {
        stagger(player, target);
      }
    }
    ExcavationFidelity.cue(this, player, "counter_heave", FxArgs.builder().flag("bank", false).integer("braces", braces)
            .integer("length", length).vector("direction", heading).flag("full", full)
            .id("block", Footing.under(player).type()).build(), FxPriority.COMBAT,
        FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.blockCrack(Footing.under(player).state()), 6 + (2 * braces), heading.x() * length * 0.5D, 0.1D,
                heading.z() * length * 0.5D, 0.6D, 0.05D)
            .chord(Sounds.ITEM_SHIELD_BLOCK, 1F, 0.5F, Sounds.BLOCK_GRAVEL_BREAK, 0.8F, 0.6F));
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    return Outcome.QUIET;
  }

  /** No attacks for {@code staggerMillis}: a mob is dazed, anything else is slowed and weakened. */
  private void stagger(PlayerRef player, LivingRef target) {
    int ticks = (int) Math.max(1L, getConfig().staggerMillis / 50L);
    if (target.isDead() || Roots.daze(this, target, ticks, player)) {
      return;
    }
    if (canDamageTarget(player, target)) {
      target.addEffect(EffectInstance.of(SLOWNESS, ticks, 2).withParticles(false));
      target.addEffect(EffectInstance.of(WEAKNESS, ticks, 1).withParticles(false));
    }
  }

  @ConfigDescription("Hits a raised shield blocks bank Braces; a perfect guard or lowering a full bank fires Landshaper's slam at the attacker.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most Braces that can be banked at levels 1, 2 and 3.", impact = "Higher values store more hits for one slam.")
    int[] braceCapByLevel = {3, 4, 5};
    @ConfigDoc(value = "Slam damage added per Brace spent, as a share of Landshaper's slam damage.", impact = "Higher values make a full bank hit harder.")
    double damagePerBrace = 0.4D;
    @ConfigDoc(value = "Blocks added to the slam line per Brace spent.", impact = "Higher values let a bank reach farther behind the attacker.")
    int lengthPerBrace = 2;
    @ConfigDoc(value = "Length of the slam line with no Braces, in blocks. Match Landshaper's own slam length.", impact = "Higher values lengthen every slam this fires.")
    int baseLength = 6;
    @ConfigDoc(value = "Milliseconds a full bank staggers what the slam hits.", impact = "Higher values keep hit targets from attacking longer.")
    long staggerMillis = 1500L;
    @ConfigDoc(value = "Milliseconds without a blocked hit before a Brace is lost.", impact = "Higher values keep a bank ready longer.")
    long decayMillis = 4000L;
    @ConfigDoc(value = "Durability the shield pays for each slam.", impact = "Higher values wear the shield faster.")
    int shieldDurability = 4;

    public Config() {
      cooldownMillisByLevel = new long[]{2000L, 2000L, 2000L};
    }
  }
}
