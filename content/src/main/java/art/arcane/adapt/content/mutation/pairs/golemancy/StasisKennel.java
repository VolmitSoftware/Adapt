package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.field.Field;
import art.arcane.adapt.api.field.FieldPort;
import art.arcane.adapt.api.field.FieldSpec;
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
import art.arcane.adapt.api.world.TimePort;
import art.arcane.adapt.api.world.UseDebounce;
import art.arcane.adapt.content.adaptation.golemancy.GolemStasis;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.golem.item.GolemItemKind;
import art.arcane.adapt.content.golem.item.GolemItems;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.event.world.ChunkEntitiesEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Golemancy leading Taming, third ability: right-click one of your pets with the Artificer's Crook to hold it in stasis
 * where it stands, the way Stasis holds a golem: it cannot move, be hurt or wander off until you wake it the same way.
 */
public final class StasisKennel extends PairAbility<StasisKennel.Config> {
  private static final int FROZEN_TICKS = 20 * 60 * 60;
  private final Map<UUID, Field> shells = new ConcurrentHashMap<>();
  private static final DataKey<UUID> HELD = DataKey.adapt("pet_stasis", DataCodecs.UUID_STRING);
  private final Map<UUID, Set<UUID>> held = new ConcurrentHashMap<>();
  private final Map<UUID, Object> timed = new ConcurrentHashMap<>();

  public StasisKennel(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("soul_lantern"));
    requires(GolemStasis.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().petsByLevel, level), 1);
  }

  @Override
  public void unregister() {
    held.clear();
    timed.clear();
    super.unregister();
  }

  /**
   * A freeze held by time scaling lives in memory only, so a pet still marked but with its AI on was frozen that way
   * and its freeze is gone or about to go with the chunk: it is released rather than left invulnerable.
   */
  @Handle(priority = EventPriority.MONITOR)
  public void on(ChunkEntitiesEvent e) {
    for (EntityRef entity : e.entities()) {
      if (entity instanceof LivingRef pet && pet.data().get(HELD) != null && pet.hasAi()) {
        release(pet);
      }
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEntityEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || e.protectionProbe() || e.hand() != Hand.MAIN_HAND
        || !GolemItems.kindOf(player.inventory().mainHand()).filter((GolemItemKind kind) -> kind == GolemItemKind.CROOK).isPresent()
        || !(e.clicked() instanceof LivingRef pet) || !TamePets.isOwnedPet(pet, player.uuid())
        || GolemancyRuntime.handle(pet).isPresent()) {
      return;
    }
    if (player.uuid().equals(pet.data().get(HELD))) {
      e.setCancelled(true);
      if (UseDebounce.mayUse(e)) {
        wake(player, pet);
      }
      return;
    }
    if (getActiveLevel(player) > 0 && Golems.level(GolemStasis.ID, player) > 0
        && fire(player, pet, pet.location(), false, pet)) {
      e.setCancelled(true);
      UseDebounce.bound(e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef pet = context(LivingRef.class);
    PlayerRef owner = use.player();
    if (pet == null) {
      return Outcome.MISSED;
    }
    Set<UUID> pets = held.computeIfAbsent(owner.uuid(), (UUID id) -> ConcurrentHashMap.newKeySet());
    if (pets.size() >= byLevel(getConfig().petsByLevel, use.level())) {
      fx(pet.location().add(0D, 0.6D, 0D), FxPriority.TRANSITION, FxKind.FUNCTIONAL, owner)
          .sound(Sounds.BLOCK_DISPENSER_FAIL, 0.5F, 1.2F);
      return Outcome.MISSED;
    }
    pets.add(pet.uuid());
    pet.data().set(HELD, owner.uuid());
    if (TimePort.current().scale(pet, 0D, FROZEN_TICKS)) {
      FieldPort.current().attach(pet, FieldSpec.builder(AdaptIds.EntityStyles.STASIS, Math.max(0.6D, pet.height() * 0.7D))
          .lifetimeTicks(FROZEN_TICKS).owner(owner)
          .args(FxArgs.builder().id("look", AdaptIds.Cues.GOLEMANCY_KENNEL_SHELL).build()).build()).ifPresent((Field shell) -> shells.put(pet.uuid(), shell));
      Object freeze = new Object();
      timed.put(pet.uuid(), freeze);
      AdaptApi.scheduler().runEntity(pet, () -> {
        if (timed.remove(pet.uuid(), freeze)) {
          release(pet);
        }
      }, FROZEN_TICKS);
    } else {
      pet.setAi(false);
    }
    pet.setInvulnerable(true);
    pet.setPersistent(true);
    cue(pet.location().add(0D, 0.6D, 0D), new FxCue(GolemancyDeclarations.CUE_KENNEL_FREEZE, FxArgs.builder()
            .number("height", pet.height()).build()), FxPriority.TRANSITION, FxKind.AESTHETIC, owner, (FxEmitter fx) -> fx
            .burst(Particles.ENCHANT, 16, 0.6D)
            .sound(Sounds.BLOCK_BEACON_DEACTIVATE, 0.5F, 1.6F));
    return Outcome.INSTANT;
  }

  private void wake(PlayerRef owner, LivingRef pet) {
    release(pet);
    cue(pet.location().add(0D, 0.6D, 0D), new FxCue(GolemancyDeclarations.CUE_KENNEL_WAKE, FxArgs.builder()
            .number("height", pet.height()).build()), FxPriority.TRANSITION, FxKind.AESTHETIC, owner, (FxEmitter fx) -> fx
            .burst(Particles.END_ROD, 8, 0.5D)
            .sound(Sounds.BLOCK_BEACON_ACTIVATE, 0.5F, 1.6F));
  }

  private void release(LivingRef pet) {
    UUID owner = pet.data().get(HELD);
    pet.data().remove(HELD);
    timed.remove(pet.uuid());
    TimePort.current().clear(pet);
    Field shell = shells.remove(pet.uuid());
    if (shell != null) {
      shell.close();
    }
    pet.setAi(true);
    pet.setInvulnerable(false);
    Set<UUID> pets = owner == null ? null : held.get(owner);
    if (pets != null) {
      pets.remove(pet.uuid());
    }
  }

  @ConfigDescription("Your pets can be held in stasis with the Crook, a few at a time.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Pets held in stasis at once at levels 1, 2 and 3.", impact = "Higher values park more pets.")
    int[] petsByLevel = {1, 2, 3};
  }
}
