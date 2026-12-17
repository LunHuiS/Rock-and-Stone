package com.rockandstone.registry;

import com.rockandstone.RockAndStoneMod;
import com.rockandstone.entity.BladeSpider;
import com.rockandstone.entity.GuardSpider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraftforge.common.ForgeSpawnEggItem;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * Entity types and their items. The guard spider is currently the only registered creature; it is
 * handed out as a spawn egg and is not part of the swarm waves yet.
 */
public final class ModEntities
{
    private static final DeferredRegister<EntityType<?>> ENTITY_TYPES =
            DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, RockAndStoneMod.MOD_ID);

    private static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, RockAndStoneMod.MOD_ID);

    /** Same hitbox as the vanilla spider, the guard only adds armour on top of the same chassis. */
    public static final RegistryObject<EntityType<GuardSpider>> GUARD_SPIDER = ENTITY_TYPES.register("guard_spider",
            () -> EntityType.Builder.of(GuardSpider::new, MobCategory.MONSTER)
                    .sized(1.4F, 0.9F)
                    .clientTrackingRange(8)
                    .build(ResourceLocation.tryBuild(RockAndStoneMod.MOD_ID, "guard_spider").toString()));

    public static final RegistryObject<Item> GUARD_SPIDER_SPAWN_EGG = ITEMS.register("guard_spider_spawn_egg",
            () -> new ForgeSpawnEggItem(GUARD_SPIDER, 0x3B2E20, 0xD9C46A, new Item.Properties()));

    /** The blade spider shares the spider chassis, its blades and fur are model and armour only. */
    public static final RegistryObject<EntityType<BladeSpider>> BLADE_SPIDER = ENTITY_TYPES.register("blade_spider",
            () -> EntityType.Builder.of(BladeSpider::new, MobCategory.MONSTER)
                    .sized(1.4F, 0.9F)
                    .clientTrackingRange(8)
                    .build(ResourceLocation.tryBuild(RockAndStoneMod.MOD_ID, "blade_spider").toString()));

    public static final RegistryObject<Item> BLADE_SPIDER_SPAWN_EGG = ITEMS.register("blade_spider_spawn_egg",
            () -> new ForgeSpawnEggItem(BLADE_SPIDER, 0x2A1D12, 0xEDEDED, new Item.Properties()));

    private ModEntities()
    {
    }

    public static void register(IEventBus modEventBus)
    {
        ENTITY_TYPES.register(modEventBus);
        ITEMS.register(modEventBus);
        modEventBus.addListener(ModEntities::registerAttributes);
        modEventBus.addListener(ModEntities::addCreativeTabItems);
    }

    private static void registerAttributes(EntityAttributeCreationEvent event)
    {
        event.put(GUARD_SPIDER.get(), GuardSpider.createAttributes().build());
        event.put(BLADE_SPIDER.get(), BladeSpider.createAttributes().build());
    }

    private static void addCreativeTabItems(BuildCreativeModeTabContentsEvent event)
    {
        if (event.getTabKey() == CreativeModeTabs.SPAWN_EGGS)
        {
            event.accept(GUARD_SPIDER_SPAWN_EGG.get());
            event.accept(BLADE_SPIDER_SPAWN_EGG.get());
        }
    }
}
