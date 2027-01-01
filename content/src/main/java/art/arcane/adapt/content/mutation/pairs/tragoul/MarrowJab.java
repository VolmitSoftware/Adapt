package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.TragoulMarrowArmor;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** TragOul leading Unarmed, third ability: a hit Marrow Armor absorbs loads your next bare hand punch with the bone. */
public final class MarrowJab extends PairAbility<MarrowJab.Config> {
  private final MarrowSpends spends = new MarrowSpends();
  private final Map<UUID, Long> loaded = new ConcurrentHashMap<>();

  public MarrowJab(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone_meal"));
    requires(TragoulMarrowArmor.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().damageByLevel, level), 1), 1);
    statLore(v, Format.duration(getConfig().loadedMillis, 0), 2);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.LOWEST)
  public void before(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player && getActiveLevel(player) > 0 && MarrowSpends.level(player) > 0) {
      spends.before(player, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player && spends.after(player, e) > 0D) {
      loaded.put(player.uuid(), System.currentTimeMillis() + getConfig().loadedMillis);
      TragoulCues.layer(player, LayerSpec.of(TragOulDeclarations.LAYER_MARROW_JAB)
          .forTicks((int) (getConfig().loadedMillis / 50L)));
    }
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.cause() != DamageCause.ENTITY_ATTACK || !(e.damager() instanceof PlayerRef player)
        || !(e.entity() instanceof LivingRef target) || !loaded.containsKey(player.uuid())
        || getActiveLevel(player) <= 0 || !bareHanded(player)) {
      return;
    }
    fire(player, target, target.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    PlayerRef player = use.player();
    Long until = loaded.remove(player.uuid());
    TragoulCues.hideLayer(player, TragOulDeclarations.LAYER_MARROW_JAB);
    if (e == null || until == null || until < System.currentTimeMillis()) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() + byLevel(getConfig().damageByLevel, use.level()));
    LivingRef target = use.target();
    if (target != null) {
      TragoulCues.play(this, target.location().add(0D, target.height() * 0.6D, 0D), TragOulDeclarations.CUE_MARROW_JAB,
          FxArgs.EMPTY, FxPriority.COMBAT, player, (FxEmitter fx) -> fx
              .burst(Particles.CRIT, 8, 0.3D)
              .sound(Sounds.BLOCK_BONE_BLOCK_HIT, 0.9F, 0.8F));
    }
    return Outcome.INSTANT;
  }

  @Override
  public void unregister() {
    loaded.clear();
    super.unregister();
  }

  private static boolean bareHanded(PlayerRef player) {
    ItemRef hand = player.inventory().mainHand();
    return hand == null || hand.isEmpty();
  }

  @ConfigDescription("A hit Marrow Armor absorbs adds damage to your next bare hand punch.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Damage added to the loaded punch at levels 1, 2 and 3.", impact = "Higher values make the punch hit harder.")
    double[] damageByLevel = {3D, 4D, 6D};
    @ConfigDoc(value = "How long a loaded punch waits for you, in milliseconds.", impact = "Higher values give you longer to throw it.")
    long loadedMillis = 10_000L;
  }
}
