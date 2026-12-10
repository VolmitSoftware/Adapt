/*------------------------------------------------------------------------------
 -   Adapt is a Skill/Integration plugin  for Minecraft Bukkit Servers
 -   Copyright (c) 2022 Arcane Arts (Volmit Software)
 -
 -   This program is free software: you can redistribute it and/or modify
 -   it under the terms of the GNU General Public License as published by
 -   the Free Software Foundation, either version 3 of the License, or
 -   (at your option) any later version.
 -
 -   This program is distributed in the hope that it will be useful,
 -   but WITHOUT ANY WARRANTY; without even the implied warranty of
 -   MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 -   GNU General Public License for more details.
 -
 -   You should have received a copy of the GNU General Public License
 -   along with this program.  If not, see <https://www.gnu.org/licenses/>.
 -----------------------------------------------------------------------------*/

package art.arcane.adapt.content.adaptation.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPresets;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.world.BlockClicks;
import art.arcane.adapt.content.item.BoundSnowBall;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockExplodeEvent;
import art.arcane.adapt.platform.event.block.BlockPistonEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.recipe.Ingredient;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.api.projectile.ThrownHit;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

public class RangedWebBomb extends SimpleAdaptation<RangedWebBomb.Config> {
  public static final Id ID = Id.adapt("ranged/webshot");
  private static final Id COBWEB = Id.minecraft("cobweb");
  private static final double WEB_REACH = 1.5D;
  private final Map<UUID, UUID> activeSnowballs = new ConcurrentHashMap<>();
  private final RangedWebs webs = new RangedWebs(this);

  public RangedWebBomb() {
    super(ID);
    registerConfiguration(Config.class);
    registerItem(BoundSnowBall.ITEM);
    registerGiveItem(Id.adapt("ranged/bound_snowball"), () -> BoundSnowBall.create(new BoundSnowBall.Data(null)));
    setLocalizationKey("adapt.ranged.web_shot");
    setIcon(COBWEB);
    setInterval(4900);
    registerRecipe(RecipeSpec.shaped(Id.adapt("ranged-web-bomb"), List.of(
            "III",
            "ISI",
            "III"), Map.of('I', Ingredient.of(COBWEB), 'S', Ingredient.of(Id.minecraft("snowball"))), BoundSnowBall.create(new BoundSnowBall.Data(null))));
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("cobweb"))
        .key("challenge_ranged_web_200")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_ranged_web_200", "ranged.web-bomb.mobs-trapped", 200, 300);
  }

  @Override
  protected void onRuntimeActivated() {
    webs.queueLoadedChunkRecovery();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent event) {
    if (event.action().isRightClick()
        && event.item() != null && BoundSnowBall.isBindableItem(event.item())
        && preferenceEnabled(event.player(), RangedPreferences.SNEAK) && !event.player().isSneaking()) {
      if (BlockClicks.opensBlock(event)) {
        event.setUseItem(UseResult.DENY);
      } else {
        event.setCancelled(true);
      }
    }
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, RangedPreferences.SNEAK);
  }



  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, TextFormat.YELLOW, "+ ", level, 1);
  }


  @Handle(priority = EventPriority.NORMAL)
  public void on(ProjectileHitEvent e) {
    ProjectileRef snowball = e.projectile();
    if (!snowball.type().equals(RangedProjectiles.SNOWBALL)) {
      return;
    }
    UUID shooterId = activeSnowballs.remove(snowball.uuid());
    if (shooterId == null) {
      return;
    }
    WebImpact impact = captureImpact(e);
    // The bomb is spent here, so no later handler may bounce or land it again.
    e.setCancelled(true);
    snowball.remove();
    if (impact == null) {
      return;
    }
    PlayerRef p = AdaptApi.platform().host().player(shooterId);
    if (p == null) {
      return;
    }
    AdaptApi.scheduler().runEntity(p, () -> authorizeImpact(p, impact, false));
  }

  private void authorizeImpact(PlayerRef p, WebImpact impact, boolean spreading) {
    if (!p.isOnline()) {
      return;
    }
    int level = getActiveLevel(p);
    if (level <= 0) {
      return;
    }

    List<RangedWebs.WebPlacement> placements = RangedWebs.placementCandidates(impact.world(), impact.x(), impact.y(), impact.z());
    if (AdaptApi.scheduler().isRegionized()) {
      for (RangedWebs.WebPlacement placement : placements) {
        if (!AdaptApi.scheduler().owns(placement.location())) {
          return;
        }
      }
    }

    Loc center = impact.center();
    AdaptApi.scheduler().runAt(center, () -> showImpactFx(p, center, impact.hitEntity()));

    long durationTicks = Math.max(1L, (long) level * 20L);
    long expiresAt = System.currentTimeMillis() + (durationTicks * 50L);
    AtomicBoolean trapCredited = new AtomicBoolean();
    for (int index = 0; index < placements.size(); index++) {
      RangedWebs.WebPlacement placement = placements.get(index);
      Runnable place = () -> webs.place(p, placement, expiresAt, () -> creditTrap(p, impact.hitEntity(), trapCredited));
      if (spreading && index > 0) {
        AdaptApi.scheduler().runAt(placement.location(), place, index);
      } else {
        place.run();
      }
    }

    if (masterworked(p)) {
      int pinTicks = (int) durationTicks;
      AdaptApi.scheduler().runAt(center, () -> pinCaught(p, center, pinTicks));
    }

    AdaptApi.scheduler().runAt(center, () -> cue(center, FxCue.of(RangedFidelity.CUE_WEB_ROT), FxPriority.TRANSITION,
            FxKind.AESTHETIC, p, (FxEmitter fallback) -> fallback
                .burst(Particles.SMOKE, 6, 0.3D)
                .sound(Sounds.BLOCK_ROOTED_DIRT_BREAK, 0.7F, 1.0F)),
        RangedWebs.delayTicksUntil(expiresAt, System.currentTimeMillis()));
  }

  /** Masterwork: pins every creature standing in the web cluster around {@code center} for as long as the webs last. */
  private void pinCaught(PlayerRef p, Loc center, int durationTicks) {
    if (!AdaptApi.scheduler().ownsArea(center, WEB_REACH, WEB_REACH)) {
      return;
    }
    for (EntityRef entity : center.world().entitiesIn(Box.around(center.position(), WEB_REACH, WEB_REACH, WEB_REACH),
        (EntityRef candidate) -> candidate instanceof LivingRef)) {
      if (!(entity instanceof LivingRef target) || target.uuid().equals(p.uuid())
          || p.uuid().equals(target.tameOwner()) || isProtectedFriendly(p, target)) {
        continue;
      }
      AdaptApi.scheduler().runEntity(target, () -> RangedSnares.pin(this, target, getConfig().masterworkPinAmplifier, durationTicks));
    }
  }

  /** Throws the web ball as a tumbling thrown item where those exist; it lands through {@link #landed}. */
  private boolean throwBall(PlayerRef p, ProjectileRef snowball) {
    ThrownPort thrown = ThrownPort.current();
    if (!thrown.available()) {
      return false;
    }
    ThrownSpec spec = ThrownSpec.builder(AdaptIds.EntityStyles.THROWN_WEB)
        .spin(25.0D)
        .gravity(0.03D)
        .onHit((ThrownHit hit) -> landed(p, hit))
        .build();
    return thrown.throwItem(p, snowball.item().copyWithAmount(1), snowball.location(), snowball.velocity(), spec)
        .isPresent();
  }

  private void landed(PlayerRef p, ThrownHit hit) {
    hit.thrown().remove();
    Loc location = hit.entity() != null ? hit.entity().location() : hit.block() != null ? hit.block().location() : hit.at();
    WorldRef world = location.world();
    if (world == null) {
      return;
    }
    WebImpact impact = new WebImpact(world, location.blockX(), location.blockY() + 1, location.blockZ(),
        hit.entity() != null);
    AdaptApi.scheduler().runEntity(p, () -> authorizeImpact(p, impact, true));
  }

  private WebImpact captureImpact(ProjectileHitEvent event) {
    Loc location;
    boolean hitEntity = event.hitEntity() != null;
    if (hitEntity) {
      location = event.hitEntity().location();
    } else if (event.hitBlock() != null) {
      location = event.hitBlock().location();
    } else {
      location = event.projectile().location();
    }
    WorldRef world = location.world();
    return world == null
        ? null
        : new WebImpact(world, location.blockX(), location.blockY() + 1, location.blockZ(), hitEntity);
  }

  private void showImpactFx(PlayerRef cause, Loc center, boolean hitEntity) {
    FxPresets.chargeRing(this, center, 8);
    cue(center, new FxCue(RangedFidelity.CUE_WEB_SPLAT, FxArgs.builder().flag("caught", hitEntity).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, cause, (FxEmitter emitter) -> emitter
            .burst(Particles.WHITE_ASH, 12, 0.4D)
            .burst(Particles.CLOUD, 6, 0.3D)
            .chord(Sounds.BLOCK_WOOL_PLACE, 0.9F, 0.7F, Sounds.BLOCK_ROOTED_DIRT_PLACE, 0.7F, 0.9F));
    if (hitEntity) {
      cue(center, FxCue.of(RangedFidelity.CUE_WEB_BIND), FxPriority.COMBAT, FxKind.AESTHETIC, cause,
          (FxEmitter fallback) -> fallback
              .particle(Particles.CRIT, 6, 0, 0.5D, 0, 0.3D, 0.0D)
              .particle(Particles.ENCHANT, 8, 0, 0.6D, 0, 0.35D, 0.0D)
              .sound(Sounds.BLOCK_WOOL_PLACE, 0.5F, 1.3F));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef snowball = e.projectile();
    if (snowball.shooter() instanceof PlayerRef p && snowball.type().equals(RangedProjectiles.SNOWBALL)
        && !RangedProjectiles.isCopy(snowball) && hasActiveAdaptation(p)) {
      if (preferenceEnabled(p, RangedPreferences.SNEAK) && !p.isSneaking()) {
        return;
      }
      if (BoundSnowBall.isBindableItem(snowball.item())) {
        if (throwBall(p, snowball)) {
          snowball.remove();
          return;
        }
        activeSnowballs.put(snowball.uuid(), p.uuid());
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityRemoveEvent e) {
    if (e.entity().type().equals(RangedProjectiles.SNOWBALL)) {
      activeSnowballs.remove(e.entity().uuid());
    }
  }

  private void creditTrap(PlayerRef player, boolean hitEntity, AtomicBoolean trapCredited) {
    if (hitEntity && trapCredited.compareAndSet(false, true)
        && !AdaptApi.scheduler().runEntity(player, () -> addStat(player, "ranged.web-bomb.mobs-trapped", 1))) {
      trapCredited.set(false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ChunkEvent event) {
    webs.onChunk(event);
  }

  //prevent piston from moving blocks // Dupe fix
  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockPistonEvent e) {
    webs.onPiston(e);
  }

  //prevent TNT from destroying blocks // Dupe fix
  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockExplodeEvent e) {
    webs.onExplode(e);
  }

  //prevent block from being destroyed // Dupe fix
  @Handle(priority = EventPriority.LOWEST)
  public void on(BlockBreakEvent e) {
    webs.onBreak(e);
  }

  //prevent Entities from destroying blocks // Dupe fix
  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityExplodeEvent e) {
    webs.onExplode(e);
  }

  @Override
  public void unregister() {
    super.unregister();
    activeSnowballs.clear();
    webs.clear();
  }

  private record WebImpact(WorldRef world, int x, int y, int z, boolean hitEntity) {
    private Loc center() {
      return new Loc(world, x + 0.5D, y + 0.5D, z + 0.5D);
    }
  }

  @ConfigDescription("Throw a crafted web snare to trap targets in cobwebs.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Slowness strength of the pin on creatures caught in the webs while the skill is masterworked; each step removes 15% movement speed.", impact = "Higher values hold caught creatures more firmly.")
    int masterworkPinAmplifier = 4;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      initialCost = 2;
    }
  }
}
