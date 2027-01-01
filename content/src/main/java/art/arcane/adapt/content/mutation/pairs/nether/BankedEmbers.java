package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.content.adaptation.nether.NetherBlazeLeech;
import art.arcane.adapt.content.adaptation.nether.NetherMagmaRetort;
import art.arcane.adapt.content.fx.ElementLooks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Nether leading Unarmed, first ability: standing in fire or on magma banks heat charges, and your next bare-hand hit
 * spends them all for fire damage and sets the target alight.
 */
public final class BankedEmbers extends PairAbility<BankedEmbers.Config> {
  private static final Set<Id> HEAT = Set.of(Id.minecraft("magma_block"), Id.minecraft("fire"), Id.minecraft("soul_fire"),
      Id.minecraft("lava"), Id.minecraft("campfire"), Id.minecraft("soul_campfire"));
  private final Map<UUID, Bank> banks = new ConcurrentHashMap<>();

  public BankedEmbers(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("campfire"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().maxChargesByLevel, level), 1);
    statLore(v, Format.f(byLevel(getConfig().damagePerChargeByLevel, level), 1), 2);
  }

  /** Charges the player holds now. */
  int charges(PlayerRef player) {
    Bank bank = banks.get(player.uuid());
    return bank == null ? 0 : bank.charges;
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player && NetherBlazeLeech.isFireDamage(e)) {
      bank(player);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    if (!e.changedBlock()) {
      return;
    }
    PlayerRef player = e.player();
    if (player.vehicle() != null) {
      return;
    }
    BlockRef feet = player.world().blockAt(player.location());
    if (HEAT.contains(feet.type()) || HEAT.contains(feet.relative(0, -1, 0).type())) {
      bank(player);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    banks.remove(e.player().uuid());
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!NetherMagmaRetort.isMelee(e.cause())) {
      return;
    }
    Adaptation.MeleeContext hit = resolveMeleeContext(e);
    if (hit == null || (hit.mainHand() != null && !hit.mainHand().isEmpty()) || charges(hit.attacker()) <= 0) {
      return;
    }
    fire(hit.attacker(), hit.target(), hit.target().location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef target = use.target();
    Bank bank = banks.remove(use.player().uuid());
    NetherKit.hideLayer(use.player(), NetherDeclarations.Layers.BANKED_EMBERS);
    if (e == null || target == null || bank == null || bank.charges <= 0) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() + (bank.charges * byLevel(getConfig().damagePerChargeByLevel, use.level())));
    NetherMagmaRetort.burn(target, NetherKit.magmaFireTicks(use.player()));
    int charges = bank.charges;
    cue(target.location().add(0D, 0.9D, 0D), new FxCue(NetherDeclarations.Cues.EMBER_RELEASE, FxArgs.builder()
            .vector("from", use.player().location().add(0D, 1.1D, 0D).position()).integer("charges", charges).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, use.player(), (FxEmitter fallback) -> fallback
            .burst(Particles.FLAME, 4 + (charges * 2), 0.35D)
            .sound(Sounds.ENTITY_BLAZE_SHOOT, 0.5F, 0.9F));
    return Outcome.INSTANT;
  }

  private void bank(PlayerRef player) {
    int level = getActiveLevel(player);
    if (level <= 0) {
      return;
    }
    long now = System.currentTimeMillis();
    Bank bank = banks.computeIfAbsent(player.uuid(), (UUID ignored) -> new Bank());
    int cap = byLevel(getConfig().maxChargesByLevel, level);
    if (bank.charges >= cap || now - bank.lastChargeMillis < getConfig().chargeMillis) {
      return;
    }
    bank.lastChargeMillis = now;
    bank.charges++;
    NetherKit.layer(player, NetherDeclarations.Layers.BANKED_EMBERS, bank.charges, 0);
    int charges = bank.charges;
    cue(player.location().add(0D, 0.2D, 0D), new FxCue(NetherDeclarations.Cues.EMBER_BANK, FxArgs.builder()
            .integer("charges", charges).build()), FxPriority.TRAIL, FxKind.FUNCTIONAL, player, (FxEmitter ignored) -> {
        });
    if (!LayerPort.current().available()) {
      ElementLooks.flames(this, player.location(), 0.45D, 0.2D + 0.05D * Math.min(6, charges), false, 8, FxKind.FUNCTIONAL,
          player);
    }
  }

  private static final class Bank {
    private int charges;
    private long lastChargeMillis;
  }

  @ConfigDescription("Standing in fire or on magma banks heat charges your next bare-hand hit spends.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Time between charges while you stand in the heat, in milliseconds.", impact = "Lower values bank charges faster.")
    long chargeMillis = 2000L;
    @ConfigDoc(value = "Most charges banked at once, at levels 1, 2 and 3.", impact = "Higher values let one hit spend more.")
    int[] maxChargesByLevel = {3, 4, 5};
    @ConfigDoc(value = "Fire damage each charge adds to the hit, at levels 1, 2 and 3.", impact = "Higher values hit harder.")
    double[] damagePerChargeByLevel = {2D, 2.5D, 3D};
  }
}
