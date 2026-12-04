package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pickaxes leading Blocking, first ability: while you Tunnel Bore with a shield in your off hand, the shield catches
 * part of each hit from behind, and every face you bore puts durability back on it.
 */
public final class MinersBulwark extends PairAbility<MinersBulwark.Config> {
  private final Map<UUID, Long> boring = new ConcurrentHashMap<>();

  public MinersBulwark(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shield"));
    requires(PickaxeSignals.TUNNEL_BORE);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().reductionByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().repairPerFaceByLevel, level), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (e.protectionProbe()) {
      return;
    }
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (level <= 0 || !PickaxeSignals.boreBreak(e) || !BlockingShields.isShield(player.inventory().offHand())) {
      return;
    }
    boring.put(player.uuid(), System.currentTimeMillis() + getConfig().guardMillis);
    ItemRef shield = player.inventory().offHand();
    if (LayerPort.current().available()) {
      LayerPort.current().show(player, LayerSpec.of(PickaxesDeclarations.LAYER_SLUNG_SHIELD).item(shield.copy())
          .forTicks((int) Math.max(1L, getConfig().guardMillis / 50L)));
    }
    if (shield.damage() > 0 && !e.isCancelled() && !Mutations.farmed(e.block())) {
      shield.setDamage(Math.max(0, shield.damage() - byLevel(getConfig().repairPerFaceByLevel, level)));
      player.inventory().setOffHand(shield);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef player) || e.damage() <= 0D) {
      return;
    }
    Long until = boring.get(player.uuid());
    EntityRef attacker = e.causingEntity() != null ? e.causingEntity() : e.damager();
    if (until == null || until < System.currentTimeMillis() || attacker == null
        || !BlockingShields.isShield(player.inventory().offHand()) || !behind(player, attacker)) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    boring.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() * (1D - byLevel(getConfig().reductionByLevel, use.level())));
    if (LayerPort.current().available() && LayerPort.current().showing(use.player(), PickaxesDeclarations.LAYER_SLUNG_SHIELD)) {
      cue(use.player().location().add(0, 1.2D, 0), FxCue.of(PickaxesDeclarations.CUE_SHIELD_PROP), FxPriority.COMBAT,
          FxKind.FUNCTIONAL, use.player(), (FxEmitter fx) -> fx.sound(Sounds.ITEM_SHIELD_BLOCK, 0.6F, 1.1F));
      return Outcome.INSTANT;
    }
    fx(use.player().location().add(0, 1, 0), FxPriority.COMBAT, FxKind.FUNCTIONAL, use.player())
        .sound(Sounds.ITEM_SHIELD_BLOCK, 0.6F, 1.1F);
    return Outcome.INSTANT;
  }

  static boolean behind(PlayerRef player, EntityRef attacker) {
    Vec3 facing = player.location().direction().withY(0D);
    Vec3 toward = attacker.location().position().subtract(player.location().position()).withY(0D);
    if (facing.lengthSquared() < 1.0E-6D || toward.lengthSquared() < 1.0E-6D) {
      return false;
    }
    return facing.normalize().dot(toward.normalize()) < -0.3D;
  }

  @ConfigDescription("While you Tunnel Bore with a shield in your off hand, it catches hits from behind and is mended by each face.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of each hit from behind the shield catches at levels 1, 2 and 3.", impact = "Higher values make boring safer.")
    double[] reductionByLevel = {0.4D, 0.6D, 0.8D};
    @ConfigDoc(value = "Shield durability restored per bored face at levels 1, 2 and 3.", impact = "Higher values mend the shield faster.")
    int[] repairPerFaceByLevel = {1, 1, 2};
    @ConfigDoc(value = "Milliseconds after a bored face that the shield keeps guarding your back.", impact = "Higher values guard longer between faces.")
    long guardMillis = 3_000L;
  }
}
