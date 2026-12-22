package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.adaptation.sword.upgraded.DuelistsVerdict;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.content.adaptation.sword.FidelityKit;
import art.arcane.adapt.content.adaptation.sword.SwordsDuelistsFocus;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Swords leading Taming, second ability: a foe busy fighting one of your pets is left out of Duelist's Focus's
 * count, so the duel holds against the one foe left for you.
 */
public final class PackDuel extends PairAbility<PackDuel.Config> {
  private static final Rgb COLLAR_GOLD = Rgb.of(0xE8C860);
  private static final int COLLAR_TICKS = 12;
  private final Map<UUID, Set<UUID>> excluded = new ConcurrentHashMap<>();
  private final Map<UUID, List<LivingRef>> newlyHeld = new ConcurrentHashMap<>();

  public PackDuel(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lead"));
    requires(SwordsDuelistsFocus.ID, DuelistsVerdict.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().petRadiusByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    if (e.damager() instanceof PlayerRef attacker && SwordsKit.isSword(attacker.inventory().mainHand())
        && e.entity() instanceof LivingRef && getActiveLevel(attacker) > 0 && widened(attacker)) {
      fire(attacker, (LivingRef) e.entity(), e.entity().location(), false, e);
      return;
    }
    if (e.entity() instanceof PlayerRef victim && SwordsKit.isSword(victim.inventory().mainHand())
        && getActiveLevel(victim) > 0 && widened(victim)) {
      fire(victim, null, victim.location(), false, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    excluded.remove(e.player().uuid());
    newlyHeld.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    PlayerRef player = use.player();
    if (e == null || !DuelHelpers.grantDuel(e, player, use.target() == null)) {
      return Outcome.MISSED;
    }
    List<LivingRef> pets = newlyHeld.remove(player.uuid());
    if (pets != null) {
      for (LivingRef pet : pets) {
        collar(player, pet);
      }
    }
    return Outcome.INSTANT;
  }

  /** The owner's own glint on the collar of a pet that has just taken a foe out of the duel. */
  private void collar(PlayerRef player, LivingRef pet) {
    double neck = Math.max(0.2D, pet.height() * 0.8D - 0.1D);
    FxArgs args = FxArgs.builder()
        .entity("pet", pet.uuid())
        .number("neck", neck)
        .number("girth", pet.width() * 0.5D + 0.04D)
        .build();
    FxAttach held = Fx.attachOwn(this, player, new FxCue(SwordsPairCues.PACK_DUEL, args), FxKind.AESTHETIC);
    if (held.active()) {
      AdaptApi.scheduler().runEntity(player, held::end, COLLAR_TICKS);
      return;
    }
    Loc at = pet.location().add(0D, neck, 0D);
    Fx.now(this, at, FxPriority.COMBAT, FxKind.AESTHETIC, player).only(player)
        .particle(Particles.CRIT, 3, 0D, 0D, 0D, 0.15D, 0D)
        .particle(Particles.dust(COLLAR_GOLD, 0.6F), 2, 0D, 0D, 0D, 0.1D, 0D);
    SwordsPack.own(this, at, player, PackLook.STAR, COLLAR_GOLD, 0.12D, 4);
  }

  private boolean widened(PlayerRef player) {
    double radius = byLevel(getConfig().petRadiusByLevel, getActiveLevel(player));
    double reach = radius * radius;
    Set<UUID> before = excluded.getOrDefault(player.uuid(), Set.of());
    Set<UUID> now = new HashSet<>();
    List<LivingRef> fresh = new ArrayList<>();
    boolean widened = DuelHelpers.widenedDuel(player, (LivingRef foe) -> {
      LivingRef fighting = DuelHelpers.targetOf(foe);
      boolean held = fighting != null && player.uuid().equals(fighting.tameOwner()) && !fighting.isDead()
          && fighting.location().sameWorld(player.location())
          && fighting.location().distanceSquared(player.location()) <= reach;
      if (held) {
        FidelityKit.clearMark(SwordsDuelistsFocus.OUTLINE_CHANNEL, foe.uuid().toString(), player);
        now.add(foe.uuid());
        if (!before.contains(foe.uuid())) {
          fresh.add(fighting);
        }
      }
      return held;
    });
    excluded.put(player.uuid(), Set.copyOf(now));
    newlyHeld.put(player.uuid(), List.copyOf(fresh));
    return widened;
  }

  @ConfigDescription("Foes busy fighting your pets do not break Duelist's Focus.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks from you a pet may fight a foe for that foe to be left out of the duel count, at levels 1, 2 and 3.", impact = "Higher values let pets hold foes further away.")
    double[] petRadiusByLevel = {8D, 12D, 16D};
  }
}
