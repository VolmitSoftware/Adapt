package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeCleaveArc;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.tragoul.CorpseLanceBolts;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityRegainHealthEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Axes leading Trag'Oul, first ability: each extra mob a cleave hits heals you a little, as Soul Siphon does, and a
 * cleave kill can fire a Corpse Lance from the body at the nearest enemy, on its own short cooldown.
 */
public final class BloodCleave extends PairAbility<BloodCleave.Config> {
  private final AxeCleaveArc arc = new AxeCleaveArc(this, () -> false);
  private final Map<UUID, Cleaved> cleaved = new ConcurrentHashMap<>();
  private final Map<UUID, Long> lanceReady = new ConcurrentHashMap<>();

  public BloodCleave(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("crimson_fungus"));
    requires(SunderingCleave.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().healPerTargetByLevel, level), 2), 1);
    statLore(v, Format.f(byLevel(getConfig().healCapByLevel, level), 0), 2);
    statLore(v, Format.duration(byLevel(getConfig().lanceCooldownMillisByLevel, level), 1), 3);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext hit = resolveMeleeContext(e, ItemKinds::isAxe);
    if (hit != null) {
      fire(hit.attacker(), hit.target(), hit.target().location(), Mutations.farmed(hit.attacker(), hit.target()), e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef primary = use.target();
    if (primary == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    EntityDamageByEntityEvent hit = context(EntityDamageByEntityEvent.class);
    double force = hit == null ? 0D : hit.finalDamage() * AxesKit.cleaveShare(player);
    List<LivingRef> side = AxesKit.cleaveTargets(arc, player, primary).stream()
        .filter((LivingRef mob) -> !TargetRules.claimed(mob) && TargetRules.harmable(this, player, mob)
            && !Mutations.farmed(player, mob)).toList();
    if (side.isEmpty()) {
      return Outcome.MISSED;
    }
    long until = System.currentTimeMillis() + getConfig().killWindowMillis;
    cleaved.values().removeIf((Cleaved entry) -> entry.until() < System.currentTimeMillis());
    for (LivingRef target : side) {
      if (cleaved.size() < getConfig().maxTracked) {
        cleaved.put(target.uuid(), new Cleaved(player.uuid(), use.level(), until, Math.min(force, target.maxHealth())));
      }
    }
    double heal = Math.min(byLevel(getConfig().healCapByLevel, use.level()),
        side.size() * byLevel(getConfig().healPerTargetByLevel, use.level()));
    player.regainHealth(heal, EntityRegainHealthEvent.Reason.MAGIC);
    Loc eye = player.location().add(0D, 1D, 0D);
    AxesKit.cue(this, eye, AxesDeclarations.CUE_BLOOD_ARC, AxesKit.arcArgs(player, AxesKit.cleaveRadius(player)),
        FxPriority.COMBAT, player, () -> {
        });
    for (LivingRef target : side) {
      Loc from = target.location().add(0D, target.height() * 0.6D, 0D);
      AxesKit.cue(this, from, AxesDeclarations.CUE_HEAL_MOTES, FxArgs.builder()
          .number("x", eye.x() - from.x()).number("y", eye.y() - from.y()).number("z", eye.z() - from.z()).build(),
          FxPriority.COMBAT, player, () -> {
          });
    }
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    Cleaved mark = cleaved.remove(e.entity().uuid());
    long now = System.currentTimeMillis();
    if (mark == null || mark.until() < now || lanceReady.getOrDefault(mark.player(), 0L) > now) {
      return;
    }
    PlayerRef player = AdaptApi.platform().host().player(mark.player());
    if (player == null || !player.isOnline() || e.killer() == null || !e.killer().uuid().equals(mark.player())) {
      return;
    }
    Loc body = e.entity().location();
    LivingRef aim = AxesKit.around(player, body, getConfig().lanceRange).stream()
        .filter((LivingRef candidate) -> !candidate.uuid().equals(e.entity().uuid()) && candidate.has(EntityTrait.ENEMY)
            && !TargetRules.claimed(candidate) && TargetRules.harmable(this, player, candidate))
        .min(Comparator.comparingDouble((LivingRef candidate) -> candidate.location().distanceSquared(body)))
        .orElse(null);
    if (aim == null) {
      return;
    }
    long lanceCooldown = byLevel(getConfig().lanceCooldownMillisByLevel, mark.level());
    lanceReady.put(mark.player(), now + lanceCooldown);
    HudStatus.cooldown(player, this, lanceCooldown);
    double damage = Math.min(getConfig().lanceCap, Math.max(getConfig().lanceDamage,
        mark.force() * byLevel(getConfig().lanceMultiplier, mark.level())));
    if (CorpseLanceBolts.fire(this, player, body.add(0D, 0.5D, 0D), aim,
        () -> AbilityDamage.deal(aim, damage, player), () -> {
        })) {
      return;
    }
    AdaptApi.scheduler().runEntity(aim, () -> AbilityDamage.deal(aim, damage, player));
    GearRigs.streak(this, body.add(0D, 0.5D, 0D), aim.location().add(0D, aim.height() * 0.5D, 0D).position(), Id.minecraft("red_stained_glass"),
        0.09D, 7, FxKind.AESTHETIC, player, GearRigs.EVERYONE);
  }

  @Override
  public void unregister() {
    cleaved.clear();
    lanceReady.clear();
    super.unregister();
  }

  private record Cleaved(UUID player, int level, long until, double force) {
  }

  @ConfigDescription("Each extra mob a cleave hits heals you, and a cleave kill fires a Corpse Lance from the body.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Health healed per extra mob cleaved at levels 1, 2 and 3.", impact = "Higher values heal more in a crowd.")
    double[] healPerTargetByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Most health one swing heals at levels 1, 2 and 3.", impact = "Higher values heal more in big crowds.")
    double[] healCapByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "Time between corpse lances at levels 1, 2 and 3, in milliseconds.", impact = "Lower values fire lances more often.")
    long[] lanceCooldownMillisByLevel = {500L, 500L, 500L};
    @ConfigDoc(value = "Damage a corpse lance deals.", impact = "Higher values make lances hurt more.")
    double lanceDamage = 4D;
    @ConfigDoc(value = "Blocks from the body a lance seeks an enemy in.", impact = "Higher values reach farther enemies.")
    double lanceRange = 8D;
    @ConfigDoc(value = "Milliseconds after a cleave a death still counts as its kill.", impact = "Raise it if kills by the cleave are missed.")
    long killWindowMillis = 1_000L;
    @ConfigDoc(value = "Most cleaved mobs remembered at once.", impact = "Lower values bound memory in big fights.")
    int maxTracked = 256;
    @ConfigDoc(value = "Lance damage as a multiple of the cleave hit, limited by victim health.", impact = "Higher values reward stronger swings.")
    double[] lanceMultiplier = {1.25D, 1.5D, 2D};
    @ConfigDoc(value = "Maximum lance damage.", impact = "Higher values increase the strongest lances.")
    double lanceCap = 24D;
  }
}
