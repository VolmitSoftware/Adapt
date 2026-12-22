package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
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
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneStormStrike;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Seaborne leading Taming, second ability: your pets call lightning in any weather, faster in rain. */
public final class StormPack extends PairAbility<StormPack.Config> {
  private final Map<UUID, Integer> bites = new ConcurrentHashMap<>();

  public StormPack(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lead"));
    requires(SeaborneStormStrike.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().everyByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    EntityRef pet = e.damager();
    UUID ownerId = pet.tameOwner();
    PlayerRef owner = ownerId == null ? null : AdaptApi.platform().host().player(ownerId);
    if (owner == null || !owner.isOnline() || !(e.entity() instanceof LivingRef target) || AbilityDamage.dealing()) {
      return;
    }
    int level = getActiveLevel(owner);
    Loc at = pet.location();
    if (level <= 0
        || SeaborneKit.stormLevel(owner) <= 0 || !SeaborneKit.strikeable(owner, target)) {
      return;
    }
    if (bites.size() > getConfig().maxTrackedPets) {
      bites.clear();
    }
    int count = bites.merge(pet.uuid(), 1, Integer::sum);
    boolean rain = at.world().hasStorm() && at.world().isRainingAt(at.blockX(), at.blockY(), at.blockZ());
    int every = byLevel(getConfig().everyByLevel, level);
    if (count >= (rain ? Math.max(1, every - 1) : every)) {
      bites.remove(pet.uuid());
      fire(owner, target, target.location(), false, new Bite(pet));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null) {
      return Outcome.MISSED;
    }
    PlayerRef owner = use.player();
    Bite bite = context(Bite.class);
    if (!SeaborneKit.bolt(owner, target, SeaborneKit.stormDamage(owner))) {
      return Outcome.MISSED;
    }
    cue(target.location().add(0D, 1D, 0D), new FxCue(SeaborneDeclarations.Cues.STORM_BITE, bite == null ? FxArgs.EMPTY
        : FxArgs.builder().entity("source", bite.pet().uuid()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, owner,
            (FxEmitter fallback) -> fallback
        .burst(Particles.ELECTRIC_SPARK, 10, 0.4D)
        .sound(Sounds.ITEM_TRIDENT_THUNDER, 0.3F, 1.6F));
    return Outcome.INSTANT;
  }

  private record Bite(EntityRef pet) {
  }

  @ConfigDescription("Pet bites call lightning in any weather. Rain shortens the interval by one bite.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Bites from one bolt to the next at levels 1, 2 and 3.", impact = "Lower values strike more often.")
    int[] everyByLevel = {4, 3, 2};
    @ConfigDoc(value = "Most pets whose bites are counted at once.", impact = "Higher values track bigger packs.")
    int maxTrackedPets = 256;
  }
}
