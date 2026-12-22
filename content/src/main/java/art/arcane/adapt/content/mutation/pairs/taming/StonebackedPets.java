package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.adaptation.taming.upgraded.Alpha;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Taming leading Pickaxe, first ability: Tame Regeneration heals your pets more while they stand on stone or deepslate,
 * and at the top level every pet of yours below Y 40 has Resistance I.
 */
public final class StonebackedPets extends PairAbility<StonebackedPets.Config> {
  private static final Id RESISTANCE = Id.minecraft("resistance");
  private static final Id STONE_BLOCK = Id.minecraft("stone");
  private static final Id DEEPSLATE_STEP = Id.minecraft("block.deepslate.step");
  private static final Set<Id> STONE = Set.of(Id.minecraft("stone"), Id.minecraft("deepslate"), Id.minecraft("cobblestone"),
      Id.minecraft("cobbled_deepslate"), Id.minecraft("andesite"), Id.minecraft("diorite"), Id.minecraft("granite"),
      Id.minecraft("tuff"), Id.minecraft("calcite"), Id.minecraft("smooth_stone"), Id.minecraft("blackstone"),
      Id.minecraft("basalt"), Id.minecraft("polished_deepslate"), Id.minecraft("deepslate_bricks"), Id.minecraft("stone_bricks"));
  private final Map<UUID, Long> healedAt = new ConcurrentHashMap<>();

  public StonebackedPets(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cobbled_deepslate"));
    requires(Alpha.ID);
    setInterval(2000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().healMultiplierByLevel, level), 2), 1);
    statLore(v, level >= getConfig().resistanceLevel ? "I" : "-", 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void unregister() {
    healedAt.clear();
    super.unregister();
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null && getActiveLevel(player) >= getConfig().resistanceLevel) {
        AdaptApi.scheduler().runEntity(player, () -> harden(player));
      }
    }
  }

  private void harden(PlayerRef player) {
    int shown = 0;
    for (LivingRef pet : TamePets.near(player, getConfig().resistanceRadius)) {
      if (pet.location().y() < getConfig().resistanceBelowY) {
        boolean show = shown < TamingLooks.PET_CAP;
        if (show) {
          shown++;
        }
        AdaptApi.scheduler().runEntity(pet, () -> {
          boolean fresh = !pet.hasEffect(RESISTANCE);
          pet.addEffect(EffectInstance.of(RESISTANCE, getConfig().resistanceTicks, 0));
          if (fresh && show) {
            GuardFx.cue(this, pet, TamingDeclarations.CUE_STONE_BACK, FxArgs.builder().flag("resist", true).build(),
                FxPriority.AMBIENT, player, (FxEmitter fallback) -> fallback.particle(GuardFx.crack(STONE_BLOCK), 3, 0D, 0.1D, 0D, 0.2D, 0D)
                    .sound(DEEPSLATE_STEP, 0.4F, 1F));
          }
        });
      }
    }
  }

  /** Fires on the hit, but {@link #run} heals a tick later, once the hit has come off the pet's health. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || e.finalDamage() <= 0D) {
      return;
    }
    PlayerRef owner = PetEvents.owner(e.entity());
    if (owner == null || e.damager() == owner || getActiveLevel(owner) <= 0 || !onStone(e.entity().location())) {
      return;
    }
    Long last = healedAt.get(e.entity().uuid());
    if (last == null || System.currentTimeMillis() - last >= getConfig().healGapMillis) {
      fire(owner, null, e.entity().location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef pet = e == null ? null : (LivingRef) e.entity();
    Alpha alpha = PairAbility.owned(Alpha.ID, Alpha.class);
    int alphaLevel = alpha == null || !alpha.isEnabled() ? 0 : alpha.getActiveLevel(use.player());
    if (pet == null || alphaLevel <= 0) {
      return Outcome.MISSED;
    }
    long now = System.currentTimeMillis();
    healedAt.put(pet.uuid(), now);
    if (healedAt.size() > 512) {
      healedAt.values().removeIf((Long at) -> now - at > 60_000L);
    }
    double heal = alpha.getRegeneration(alphaLevel) * (byLevel(getConfig().healMultiplierByLevel, use.level()) - 1D);
    PlayerRef owner = use.player();
    AdaptApi.scheduler().runEntity(pet, () -> {
      if (pet.isValid() && !pet.isDead()) {
        pet.heal(heal);
        Loc feet = pet.location();
        Id block = feet.world().blockAt(feet.add(0, -0.5D, 0)).type();
        GuardFx.cue(this, pet, TamingDeclarations.CUE_STONE_BACK, FxArgs.builder().id("block", block).build(), FxPriority.GAMEPLAY,
            owner, (FxEmitter fallback) -> fallback.particle(GuardFx.crack(block), 4, 0D, 0.1D, 0D, 0.25D, 0D)
                .sound(Sounds.BLOCK_STONE_PLACE, 0.4F, 1.2F));
      }
    }, 1L);
    return Outcome.INSTANT;
  }

  private static boolean onStone(Loc at) {
    return STONE.contains(at.world().blockAt(at.add(0, -0.5D, 0)).type());
  }

  @ConfigDescription("Pets heal more on stone, and at the top level resist damage deep underground.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Multiplier on Tame Regeneration's heal while a pet stands on stone, at levels 1, 2 and 3.", impact = "Higher values heal pets more underground.")
    double[] healMultiplierByLevel = {1.75D, 2D, 2.5D};
    @ConfigDoc(value = "Time between two extra heals of the same pet, in milliseconds, matching Tame Regeneration.", impact = "Lower values heal more often.")
    long healGapMillis = 6_000L;
    @ConfigDoc(value = "Ability level from which deep pets have Resistance I.", impact = "Lower values give Resistance sooner.")
    int resistanceLevel = 3;
    @ConfigDoc(value = "Height below which pets have Resistance I.", impact = "Higher values protect shallower pets.")
    double resistanceBelowY = 40D;
    @ConfigDoc(value = "Radius around you in which deep pets are protected, in blocks.", impact = "Higher values protect farther pets.")
    double resistanceRadius = 48D;
    @ConfigDoc(value = "Ticks each Resistance refresh lasts.", impact = "Higher values keep it through gaps in the refresh.")
    int resistanceTicks = 60;
  }
}
