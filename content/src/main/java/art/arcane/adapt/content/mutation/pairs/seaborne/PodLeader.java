package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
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
import art.arcane.adapt.content.adaptation.taming.TamingDamage;
import art.arcane.adapt.content.adaptation.taming.TamingHealthBoost;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Seaborne leading Taming, first ability: a dolphin fed raw fish follows you as a pet for a while and fights for you. */
public final class PodLeader extends PairAbility<PodLeader.Config> {
  private static final Id DOLPHIN = Id.minecraft("dolphin");
  private static final Set<Id> FISH = Set.of(Id.minecraft("cod"), Id.minecraft("salmon"));
  private static final DataKey<String> LEADER = DataKey.adapt("seaborne_pod_leader", DataCodecs.STRING);

  private final Map<UUID, MobRef> pods = playerState();

  public PodLeader(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tropical_fish"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().minutesByLevel, level) * 60_000L, 0), 1);
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(PlayerInteractEntityEvent e) {
    PlayerRef player = e.player();
    if (!(e.clicked() instanceof MobRef dolphin) || !DOLPHIN.equals(dolphin.type()) || getActiveLevel(player) <= 0
        || !FISH.contains(player.inventory().mainHand().type())) {
      return;
    }
    fire(player, dolphin, dolphin.location(), false, e);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player)) {
      return;
    }
    MobRef dolphin = pods.get(player.uuid());
    EntityRef source = e.damager() instanceof ProjectileRef shot ? shot.shooter() : e.damager();
    if (dolphin != null && dolphin.isValid() && source instanceof LivingRef attacker && !attacker.uuid().equals(dolphin.uuid())) {
      AdaptApi.scheduler().runEntity(dolphin, () -> dolphin.setTarget(attacker));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    MobRef dolphin = pods.remove(e.player().uuid());
    if (dolphin != null) {
      AdaptApi.scheduler().runEntity(dolphin, () -> release(dolphin));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    if (!(use.target() instanceof MobRef dolphin)) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    ItemRef fish = player.inventory().mainHand();
    if (!FISH.contains(fish.type())) {
      return Outcome.MISSED;
    }
    PlayerInteractEntityEvent feed = context(PlayerInteractEntityEvent.class);
    if (feed != null) {
      feed.setCancelled(true);
    }
    fish.setAmount(fish.amount() - 1);
    player.inventory().setMainHand(fish.amount() <= 0 ? AdaptApi.platform().host().items().empty() : fish);
    MobRef previous = pods.put(player.uuid(), dolphin);
    if (previous != null && !previous.uuid().equals(dolphin.uuid())) {
      AdaptApi.scheduler().runEntity(previous, () -> release(previous));
    }
    long ticks = byLevel(getConfig().minutesByLevel, use.level()) * 1200L;
    String stamp = player.uuid() + "@" + (System.currentTimeMillis() + ticks * 50L);
    dolphin.data().set(LEADER, stamp);
    int health = SeaborneKit.level(player, TamingHealthBoost.ID);
    int damage = SeaborneKit.level(player, TamingDamage.ID);
    AdaptAttributeService attributes = AdaptAttributeService.get();
    if (health > 0) {
      attributes.applyTimed(dolphin, getId().toString(), "health", Attributes.MAX_HEALTH, health * getConfig().healthPerLevel,
          AttributeOperation.ADD_VALUE, ticks);
    }
    if (damage > 0) {
      attributes.applyTimed(dolphin, getId().toString(), "damage", Attributes.ATTACK_DAMAGE, damage * getConfig().damagePerLevel,
          AttributeOperation.ADD_VALUE, ticks);
    }
    follow(player, dolphin, stamp);
    SeaborneKit.layer(dolphin, SeaborneDeclarations.Layers.POD, 0, (int) ticks);
    cue(dolphin.location().add(0D, 0.5D, 0D), new FxCue(SeaborneDeclarations.Cues.POD_BOND, FxArgs.builder().entity("target", player.uuid()).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
        .particle(Particles.HEART, 4, 0D, 0.3D, 0D, 0.4D, 0D)
        .sound(Sounds.ENTITY_DOLPHIN_SPLASH, 0.7F, 1.4F));
    return Outcome.INSTANT;
  }

  private void follow(PlayerRef player, MobRef dolphin, String stamp) {
    AdaptApi.scheduler().runEntity(dolphin, () -> {
      if (!dolphin.isValid() || dolphin.isDead() || !stamp.equals(dolphin.data().get(LEADER))) {
        return;
      }
      long until = Long.parseLong(stamp.substring(stamp.indexOf('@') + 1));
      if (!player.isOnline() || System.currentTimeMillis() > until || pods.get(player.uuid()) != dolphin) {
        release(dolphin);
        pods.remove(player.uuid(), dolphin);
        return;
      }
      if (dolphin.target() == null && dolphin.location().sameWorld(player.location())
          && dolphin.location().distance(player.location()) > getConfig().followDistance) {
        dolphin.pathTo(player.location(), getConfig().followSpeed);
      }
      follow(player, dolphin, stamp);
    }, 20);
  }

  private void release(MobRef dolphin) {
    dolphin.data().remove(LEADER);
    AdaptAttributeService.get().removeAll(dolphin, getId().toString());
  }

  @ConfigDescription("Feed a dolphin raw cod or salmon and it follows you as a pet for a while, with Tame Health and Tame Damage, and goes for whatever hits you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Minutes the dolphin stays with you at levels 1, 2 and 3.", impact = "Higher values keep it longer.")
    int[] minutesByLevel = {6, 12, 20};
    @ConfigDoc(value = "Max health the dolphin gains per Tame Health level.", impact = "Higher values make it tougher.")
    double healthPerLevel = 4D;
    @ConfigDoc(value = "Attack damage the dolphin gains per Tame Damage level.", impact = "Higher values make it hit harder.")
    double damagePerLevel = 1D;
    @ConfigDoc(value = "Distance in blocks past which the dolphin swims back to you.", impact = "Lower values keep it closer.")
    double followDistance = 6D;
    @ConfigDoc(value = "Speed the dolphin swims back at.", impact = "Higher values bring it back faster.")
    double followSpeed = 1.4D;
  }
}
