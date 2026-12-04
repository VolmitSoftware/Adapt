package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeCleaveArc;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneHydroJet;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.seaborne.SeaborneKit;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Axes leading Seaborne, second ability: the first axe hit after a Hydro Jet cleaves all the way around you. */
public final class JetCleave extends PairAbility<JetCleave.Config> {
  private final AxeCleaveArc arc = new AxeCleaveArc(this, () -> false);
  private final Map<UUID, Long> jets = new ConcurrentHashMap<>();

  public JetCleave(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("nautilus_shell"));
    requires(SeaborneHydroJet.ID);
    SeaborneKit.onJet(this, (PlayerRef player, Vec3 heading) -> arm(player));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().windowMillisByLevel, level), 1), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    PlayerRef player = e.player();
    if (e.isSneaking() && player.isSwimming()
        && player.velocity().lengthSquared() >= getConfig().jetSpeed * getConfig().jetSpeed) {
      arm(player);
    }
  }

  private void arm(PlayerRef player) {
    if (getActiveLevel(player) > 0 && ItemKinds.isAxe(player.inventory().mainHand())
        && SeaborneKit.jetLevel(player) > 0) {
      jets.put(player.uuid(), System.currentTimeMillis());
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext hit = resolveMeleeContext(e, ItemKinds::isAxe);
    if (hit == null) {
      return;
    }
    PlayerRef player = hit.attacker();
    Long jetAt = jets.get(player.uuid());
    if (jetAt == null) {
      return;
    }
    if (System.currentTimeMillis() - jetAt > byLevel(getConfig().windowMillisByLevel, hit.level())) {
      jets.remove(player.uuid());
      return;
    }
    if (fire(player, hit.target(), hit.target().location(), false, e)) {
      jets.remove(player.uuid());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef primary = use.target();
    if (e == null || primary == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    SunderingCleave cleave = AxesKit.sunderingCleave(player);
    double radius = cleave != null ? cleave.getConfig().radius : getConfig().radius;
    double damage = e.damage() * (cleave != null ? AxesKit.cleaveShare(player) : getConfig().damageShare);
    Set<UUID> skip = new HashSet<>();
    skip.add(primary.uuid());
    for (LivingRef cone : AxesKit.cleaveTargets(arc, player, primary)) {
      skip.add(cone.uuid());
    }
    List<LivingRef> around = AxesKit.around(player, player.location(), radius);
    int struck = 0;
    for (LivingRef target : around) {
      if (struck >= getConfig().maxTargets || skip.contains(target.uuid()) || target instanceof PlayerRef
          || !canDamageTarget(player, target)) {
        continue;
      }
      AdaptApi.scheduler().runEntity(target, () -> AbilityDamage.deal(target, damage, player));
      struck++;
    }
    AxesKit.cue(this, player.location().add(0D, 1D, 0D), AxesDeclarations.CUE_JET_CLEAVE,
        FxArgs.builder().number("radius", radius).build(), FxPriority.COMBAT, player,
        () -> {
          GearRigs.crown(this, player.location(), 0.5D, radius, 1.1D, GearRigs.WATER, 10, FxKind.AESTHETIC, player, GearRigs.FALLBACK);
          fx(player.location().add(0D, 1D, 0D), FxPriority.COMBAT, FxKind.AESTHETIC, player).sound(Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 1F, 0.7F);
        });
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    jets.remove(e.player().uuid());
  }

  @ConfigDescription("A Hydro Jet with an axe in hand makes your next axe hit cleave all the way around you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long after the jet the hit still counts at levels 1, 2 and 3, in milliseconds.", impact = "Higher values give more time to reach the mob.")
    long[] windowMillisByLevel = {1_000L, 1_500L, 2_000L};
    @ConfigDoc(value = "Speed in blocks per tick that marks a sneak in water as a jet.", impact = "Lower values count weaker jets.")
    double jetSpeed = 0.5D;
    @ConfigDoc(value = "Reach of the ring without Sundering Cleave, in blocks.", impact = "Higher values reach farther mobs.")
    double radius = 3D;
    @ConfigDoc(value = "Share of the hit dealt to each mob in the ring without Sundering Cleave.", impact = "Higher values make the ring hit harder.")
    double damageShare = 0.5D;
    @ConfigDoc(value = "Most mobs the ring strikes.", impact = "Higher values strike more of a crowd.")
    int maxTargets = 8;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 10_000L};
    }
  }
}
