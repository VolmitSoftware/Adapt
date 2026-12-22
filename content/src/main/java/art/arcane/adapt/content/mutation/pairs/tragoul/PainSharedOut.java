package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.TragoulGlobe;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * TragOul leading Taming, third ability: Globe of Pain also splits your melee hits onto the mobs your pets are biting,
 * wherever they are in the fight.
 */
public final class PainSharedOut extends PairAbility<PainSharedOut.Config> {
  private static final int MAX_BITTEN = 16;
  private final ThornsHitsGlobe hits = new ThornsHitsGlobe(playerState());
  private final Map<UUID, Map<UUID, Bite>> bitten = new ConcurrentHashMap<>();

  public PainSharedOut(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lead"));
    requires(TragoulGlobe.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
  }

  @Override
  public void unregister() {
    bitten.clear();
    super.unregister();
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    bitten.remove(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void bite(EntityDamageByEntityEvent e) {
    UUID owner = e.damager().tameOwner();
    if (owner == null || !(e.entity() instanceof LivingRef victim) || victim instanceof PlayerRef
        || owner.equals(victim.tameOwner())) {
      return;
    }
    PlayerRef player = AdaptApi.platform().host().player(owner);
    if (player == null || getActiveLevel(player) <= 0) {
      return;
    }
    Map<UUID, Bite> bites = bitten.computeIfAbsent(owner, (UUID ignored) -> new ConcurrentHashMap<>());
    long now = System.currentTimeMillis();
    bites.values().removeIf((Bite old) -> now - old.at() > getConfig().biteMemoryMillis);
    if (bites.size() < MAX_BITTEN || bites.containsKey(victim.uuid())) {
      bites.put(victim.uuid(), new Bite(victim, now, e.damager()));
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.LOWEST, ignoreCancelled = false)
  public void opened(EntityDamageByEntityEvent e) {
    if (e.damager() instanceof PlayerRef player && bitten.containsKey(player.uuid())) {
      hits.open(e);
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void closed(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef target)) {
      return;
    }
    List<LivingRef> shares = hits.close(e);
    Map<UUID, Bite> bites = bitten.get(player.uuid());
    if (shares == null || bites == null || bites.isEmpty() || e.isCancelled() || AbilityDamage.fixed(e)
        || getActiveLevel(player) <= 0 || ThornsHits.level(player, TragoulGlobe.ID) <= 0) {
      return;
    }
    List<UUID> skip = new ArrayList<>();
    skip.add(target.uuid());
    for (LivingRef share : shares) {
      skip.add(share.uuid());
    }
    fire(player, target, null, false, new Split(e.damage(), skip));
  }

  @Override
  public Outcome run(BlockUse use) {
    Split split = context(Split.class);
    PlayerRef player = use.player();
    Map<UUID, Bite> bites = bitten.get(player.uuid());
    if (split == null || bites == null || !(split.damage() > 0D)) {
      return Outcome.MISSED;
    }
    double range = byLevel(getConfig().rangeByLevel, use.level());
    double rangeSquared = range * range;
    long now = System.currentTimeMillis();
    Loc here = player.location();
    LivingRef struck = use.target();
    Loc chest = struck == null ? here.add(0, 1D, 0) : struck.location().add(0, struck.height() * 0.6D, 0);
    int shared = 0;
    for (Bite bite : bites.values()) {
      if (shared >= getConfig().maxTargets) {
        break;
      }
      LivingRef mob = bite.mob();
      if (now - bite.at() > getConfig().biteMemoryMillis || split.skip().contains(mob.uuid()) || !mob.isValid()
          || mob.isDead() || !mob.world().equals(player.world())
          || mob.location().distanceSquared(here) > rangeSquared || !canDamageTarget(player, mob)) {
        continue;
      }
      ThornsHits.strike(this, player, mob, split.damage());
      Loc at = mob.location();
      FxArgs.Builder args = TragoulCues.toward(chest, at.add(0, mob.height() * 0.6D, 0)).id("species", bite.pet().type());
      if (bite.pet().isValid()) {
        Loc pet = bite.pet().location().add(0, bite.pet().height() * 0.6D, 0);
        args.number("px", pet.x() - chest.x()).number("py", pet.y() - chest.y()).number("pz", pet.z() - chest.z());
      }
      TragoulCues.play(this, chest, TragOulDeclarations.CUE_PET_LINK, args.build(), FxPriority.COMBAT, player,
          (FxEmitter tether) -> Looks.tetherRig(this, chest, at.add(0D, mob.height() * 0.6D, 0D), 8,
              SkillMaterial.TRAGOUL_BLOOD, FxKind.AESTHETIC, player));

      shared++;
    }
    return shared > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  private record Bite(LivingRef mob, long at, EntityRef pet) {
  }

  private record Split(double damage, List<UUID> skip) {
  }

  @ConfigDescription("Globe of Pain splits your melee hits onto the mobs your pets are biting.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks from you within which pet-bitten mobs share your hit, at levels 1, 2 and 3.", impact = "Higher values reach pets fighting further away.")
    double[] rangeByLevel = {8D, 12D, 16D};
    @ConfigDoc(value = "Most pet-bitten mobs one hit is split onto.", impact = "Higher values spread each hit wider.")
    int maxTargets = 4;
    @ConfigDoc(value = "How long a mob counts as bitten after a pet's bite, in milliseconds.", impact = "Higher values keep mobs in the split longer.")
    long biteMemoryMillis = 5_000L;

    public Config() {
      cooldownMillisByLevel = new long[]{1_000L, 1_000L, 1_000L};
    }
  }
}
