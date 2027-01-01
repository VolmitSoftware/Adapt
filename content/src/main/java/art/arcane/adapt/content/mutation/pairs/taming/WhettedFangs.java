package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.sword.SwordsWhetstoneRitual;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Taming leading Swords, third ability: sneak-right-click a grindstone with a bone to sharpen your pets' bites for ten
 * minutes, paid in levels, as Whetstone Ritual sharpens a sword.
 */
public final class WhettedFangs extends PairAbility<WhettedFangs.Config> {
  private static final Id GRINDSTONE = Id.minecraft("grindstone");
  private static final Id BONE = Id.minecraft("bone");
  private static final Id MODIFIER = Id.adapt("signature-whetted-fangs");
  private static final Id NODAMAGE = Id.minecraft("entity.player.attack.nodamage");
  private static final long NICK_GAP_MILLIS = 1_000L;
  private final Map<UUID, Long> sharpUntil = new ConcurrentHashMap<>();
  private final Map<UUID, Long> nickedAt = new ConcurrentHashMap<>();

  public WhettedFangs(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("grindstone"));
    requires(SwordsWhetstoneRitual.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().damageByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().levelCostByLevel, level), 2);
  }

  @Override
  public void unregister() {
    sharpUntil.clear();
    nickedAt.clear();
    super.unregister();
  }

  private List<LivingRef> fighters(PlayerRef player) {
    return TamePets.near(player, getConfig().radius).stream()
        .filter((LivingRef pet) -> pet.hasAttribute(Attributes.ATTACK_DAMAGE)).toList();
  }

  @ReceiveCancelledEvents
  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (e.hand() != Hand.MAIN_HAND || !e.startsItemUse() || !player.isSneaking()
        || !BONE.equals(player.inventory().mainHand().type()) || getActiveLevel(player) <= 0
        || PetEvents.level(SwordsWhetstoneRitual.ID, player) <= 0) {
      return;
    }
    boolean wheel = e.clickedBlock() != null && GRINDSTONE.equals(e.clickedBlock().type()) && !e.isUseDenied();
    boolean kit = e.startsAirItemUse() && (GRINDSTONE.equals(player.inventory().offHand().type())
        || player.inventory().offHand().isEmpty() && player.inventory().contains(GRINDSTONE, 1));
    if (!wheel && !kit) {
      return;
    }
    int cost = byLevel(getConfig().levelCostByLevel, getActiveLevel(player));
    if (fighters(player).isEmpty()) {
      HudStatus.show(player, Text.key(PairMessages.signatureKey(getSlot()) + ".no_pet").resolve(player));
      return;
    }
    if (player.level() < cost) {
      HudStatus.show(player, Text.key(PairMessages.signatureKey(getSlot()) + ".levels").with("levels", cost).resolve(player));
      return;
    }
    fire(player, null, wheel ? e.clickedBlock().location() : player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerInteractEvent e = context(PlayerInteractEvent.class);
    PlayerRef player = use.player();
    int cost = byLevel(getConfig().levelCostByLevel, use.level());
    List<LivingRef> pets = fighters(player);
    if (e == null || pets.isEmpty() || player.level() < cost) {
      return Outcome.MISSED;
    }
    boolean portable = e.startsAirItemUse();
    e.setCancelled(true);
    player.setLevel(player.level() - cost);
    double damage = byLevel(getConfig().damageByLevel, use.level());
    int shown = 0;
    for (LivingRef pet : pets) {
      boolean show = shown < TamingLooks.PET_CAP;
      if (show) {
        shown++;
      }
      AdaptApi.scheduler().runEntity(pet, () -> {
        sharpen(pet, damage);
        if (show) {
          GuardFx.cue(this, DosedBite.mouth(pet), TamingDeclarations.CUE_FANG_GLINT, FxArgs.EMPTY, FxPriority.AMBIENT, player,
              (FxEmitter fallback) -> fallback.particle(Particles.WAX_OFF, 2, 0D, 0D, 0D, 0.05D, 0D));
        }
      });
    }
    long now = System.currentTimeMillis();
    HudStatus.duration(player.uuid(), this, now, getConfig().sharpTicks * 50L);
    Loc wheel = portable ? player.location().add(0D, 1.1D, 0D) : use.at().add(0.5D, 1.1D, 0.5D);
    FxArgs facing = FxArgs.builder().vector("direction", player.location().direction()).build();
    GuardFx.cue(this, wheel, TamingDeclarations.CUE_SHARPEN, facing, FxPriority.GAMEPLAY, player,
        (FxEmitter emitter) -> emitter.burst(Particles.CRIT, 12, 0.5D));
    return Outcome.INSTANT;
  }

  /** A thin steel nick on the side of whatever a sharpened pet bites, at most once a second per pet. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof LivingRef pet) || !(e.entity() instanceof LivingRef target)) {
      return;
    }
    Long until = sharpUntil.get(pet.uuid());
    long now = System.currentTimeMillis();
    if (until == null || until < now) {
      return;
    }
    Long last = nickedAt.get(pet.uuid());
    if (last != null && now - last < NICK_GAP_MILLIS) {
      return;
    }
    nickedAt.put(pet.uuid(), now);
    PlayerRef owner = PetEvents.owner(pet);
    Vec3 heading = target.location().position().subtract(pet.location().position());
    FxArgs args = FxArgs.builder().vector("direction", heading).build();
    GuardFx.cue(this, FxAnchors.contact(target, pet.location()), TamingDeclarations.CUE_FANG_NICK, args, FxPriority.COMBAT, owner,
        (FxEmitter fallback) -> fallback.particle(Particles.CRIT, 2, 0D, 0D, 0D, 0.1D, 0D).sound(NODAMAGE, 0.3F, 1.5F));
  }

  private void sharpen(LivingRef pet, double damage) {
    if (!pet.hasAttribute(Attributes.ATTACK_DAMAGE)) {
      return;
    }
    long until = System.currentTimeMillis() + (getConfig().sharpTicks * 50L);
    sharpUntil.put(pet.uuid(), until);
    pet.setTransientModifier(Attributes.ATTACK_DAMAGE, new AttributeMod(MODIFIER, damage, AttributeOperation.ADD_VALUE));
    AdaptApi.scheduler().runEntity(pet, () -> dull(pet, until), getConfig().sharpTicks);
  }

  private void dull(LivingRef pet, long until) {
    if (sharpUntil.remove(pet.uuid(), until)) {
      nickedAt.remove(pet.uuid());
      pet.removeModifier(Attributes.ATTACK_DAMAGE, MODIFIER);
    }
  }

  @ConfigDescription("Sharpen the bites of nearby pets for ten minutes with a placed or carried grindstone. Higher ranks cost fewer levels.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Bite damage added at levels 1, 2 and 3.", impact = "Higher values make sharpened pets hit harder.")
    double[] damageByLevel = {1D, 2D, 3D};
    @ConfigDoc(value = "Experience levels the sharpening costs at levels 1, 2 and 3.", impact = "Higher values make it cost more.")
    int[] levelCostByLevel = {3, 2, 1};
    @ConfigDoc(value = "How long the sharpening lasts, in ticks.", impact = "Higher values keep pets sharp longer.")
    long sharpTicks = 12_000L;
    @ConfigDoc(value = "Radius around you in which pets are sharpened, in blocks.", impact = "Higher values sharpen farther pets.")
    double radius = 24D;
  }
}
