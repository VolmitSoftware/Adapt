package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.stealth.LoseTarget;
import art.arcane.adapt.content.adaptation.stealth.StealthFx;
import art.arcane.adapt.content.adaptation.stealth.StealthShadowDecoy;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Agility leading Stealth, second ability: an air dash made while invisible keeps you hidden, and the mobs hunting you
 * nearby lose your trail as you go.
 */
public final class ShadowDash extends PairAbility<ShadowDash.Config> {
  private static final Id CUE_SMOKE = Id.adapt("agility/shadow_dash");
  private static final int SMOKE_TICKS = 40;
  private static final Id INVISIBILITY = Id.minecraft("invisibility");
  private final AgilityMoves.DashSpotter dashes = new AgilityMoves.DashSpotter(this, this::watchesDash, this::onDash);
  private final Map<UUID, Integer> used = playerState();
  private final Map<UUID, Set<UUID>> shaken = playerState();

  public ShadowDash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ink_sac"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().dashesByLevel, level)), 1);
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerInteractEvent e) {
    dashes.before(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(PlayerInteractEvent e) {
    dashes.after(e);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityPotionEffectEvent e) {
    if (e.entity() instanceof PlayerRef player && (INVISIBILITY.equals(e.modifiedType()) || AdaptIds.Effects.VEIL.equals(e.modifiedType()))
        && (e.action() == EntityPotionEffectEvent.Action.REMOVED || e.action() == EntityPotionEffectEvent.Action.CLEARED)) {
      used.remove(player.uuid());
      shaken.remove(player.uuid());
    }
  }

  // Target goals can pick up an armored player again on the very next tick.
  @Handle(priority = EventPriority.LOWEST)
  public void on(EntityTargetEvent e) {
    if (e.target() instanceof PlayerRef player) {
      Set<UUID> hunters = shaken.get(player.uuid());
      if (hunters != null && hunters.contains(e.entity().uuid()) && hidden(player)) {
        e.setCancelled(true);
      }
    }
  }

  private boolean watchesDash(PlayerRef player) {
    return getActiveLevel(player) > 0;
  }

  private void onDash(PlayerRef player) {
    if (!hidden(player)) {
      used.remove(player.uuid());
      return;
    }
    if (used.getOrDefault(player.uuid(), 0) < byLevel(getConfig().dashesByLevel, getActiveLevel(player))) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    double radius = byLevel(getConfig().radiusByLevel, use.level());
    int lost = 0;
    Set<UUID> hunters = new HashSet<>();
    for (EntityRef nearby : player.nearbyEntities(radius, radius, radius)) {
      if (nearby instanceof MobRef mob) {
        LivingRef target = mob.target();
        if (target != null && target.uuid().equals(player.uuid())) {
          if (!LoseTarget.seesThrough(mob)) {
            hunters.add(mob.uuid());
          }
          LoseTarget.drop(mob);
          lost++;
        }
      }
    }
    if (lost == 0) {
      return Outcome.MISSED;
    }
    used.merge(player.uuid(), 1, Integer::sum);
    if (!hunters.isEmpty()) {
      UUID id = player.uuid();
      Set<UUID> lostTargets = Set.copyOf(hunters);
      shaken.put(id, lostTargets);
      AdaptApi.scheduler().runEntity(player, () -> {
        if (shaken.get(id) == lostTargets) {
          shaken.remove(id, lostTargets);
        }
      }, 10L);
    }
    StealthShadowDecoy shadows = owned(StealthShadowDecoy.ID, StealthShadowDecoy.class);
    if (shadows != null) {
      shadows.spawnDouble(this, player, player.location(), SMOKE_TICKS, 0D, mob -> false, 1);
    }
    cue(player.location(), AgilityMoves.cue(CUE_SMOKE, this), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.particle(Particles.SMOKE, 2, 0, 0.13D, 0, 0.1D, 0.005D));
    return Outcome.INSTANT;
  }

  private static boolean hidden(PlayerRef player) {
    return player.isInvisible() || StealthFx.veiled(player);
  }

  @ConfigDescription("An air dash while invisible keeps you hidden and makes nearby hunters lose you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Hidden dashes per stretch of invisibility at levels 1, 2 and 3.", impact = "Higher values shake hunters off more often.")
    int[] dashesByLevel = {1, 2, 3};
    @ConfigDoc(value = "Radius in which hunters lose you at levels 1, 2 and 3, in blocks.", impact = "Higher values shake off more hunters.")
    double[] radiusByLevel = {6D, 8D, 10D};
  }
}
