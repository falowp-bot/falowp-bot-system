package com.blr19c.falowp.bot.system.adapter

import com.blr19c.falowp.bot.system.Log
import com.blr19c.falowp.bot.system.api.BotApi
import com.blr19c.falowp.bot.system.api.BotTarget
import com.blr19c.falowp.bot.system.plugin.PluginBotApi
import com.blr19c.falowp.bot.system.scheduling.api.SchedulingBotApiSupport
import com.blr19c.falowp.bot.system.systemConfigListProperty
import com.blr19c.falowp.bot.system.utils.ScanUtils
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.reflect.KClass
import kotlin.streams.asSequence
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * 对于不同的api适配
 */
@Suppress("UNUSED")
object AdapterApplication : Log {

    @Volatile
    private var loadingStarted = false
    @Volatile
    private var expectedAdapterCount = 0
    private val loadAdapter = CopyOnWriteArrayList<BotAdapterInterface>()
    private val supportOwners = ConcurrentHashMap<SchedulingBotApiSupport, String>()
    private val botApiSupportList = CopyOnWriteArrayList<SchedulingBotApiSupport>()

    /**
     * 初始化协议适配器
     */
    suspend fun configure() = coroutineScope {
        log().info("初始化协议适配")
        val botAdapterRegister = BotAdapterRegister(loadAdapter)
        val list = systemConfigListProperty("adapterPackage") { emptyList() }
        val adapters = list.map(ScanUtils::scanPackage)
            .flatMap { it.stream().asSequence() }
            .filter { it.isAnnotationPresent(BotAdapter::class.java) }
            .distinct()
        expectedAdapterCount = adapters.size
        loadingStarted = true
        adapters.forEach { launch { initAdapter(it, botAdapterRegister) } }
        if (adapters.isEmpty()) {
            log().info("初始化协议适配-没有加载任何协议适配")
        }
        log().info("初始化协议适配完成")
    }

    /**
     * 初始化单个协议适配器
     */
    private suspend fun initAdapter(adapter: Class<*>, botAdapterRegister: BotAdapterRegister): BotAdapterInfo? {
        val annotation = adapter.getAnnotation(BotAdapter::class.java) ?: return null
        @Suppress("UNCHECKED_CAST")
        adapter as Class<out BotAdapterInterface>
        val adapterInstance = adapter.constructors.first().newInstance() as BotAdapterInterface
        AdapterRuntime.start(adapter.name, adapterInstance, botAdapterRegister)
        return BotAdapterInfo(annotation.name, adapter)
    }

    /**
     * 协议适配器是否加载完成
     */
    fun isLoadingCompleted(): Boolean {
        return loadingStarted && expectedAdapterCount == loadAdapter.size
    }

    /**
     * 获取定时任务BotApi支持列表
     */
    fun botApiSupportList(): List<SchedulingBotApiSupport> {
        return botApiSupportList.filter { (it.adapterId() ?: supportOwners[it])?.let(AdapterRuntime::available) != false }
    }

    /**
     * 注册定时任务BotApi支持
     */
    fun botApiSupportRegister(botApiSupport: SchedulingBotApiSupport) {
        AdapterRuntime.currentOwner()?.let { supportOwners[botApiSupport] = it }
        botApiSupportList.addIfAbsent(botApiSupport)
        botApiSupportList.sortBy(SchedulingBotApiSupport::order)
    }

    /**
     * 取消机器人支持注册
     */
    fun botApiSupportUnregister(botApiSupport: SchedulingBotApiSupport) {
        botApiSupportList.remove(botApiSupport)
        supportOwners.remove(botApiSupport)
    }

    /**
     * 根据明确的目标获取机器人,不按优先级猜测账号
     */
    suspend fun resolveBot(target: BotTarget, originalClass: KClass<*>): BotApi {
        val supports = botApiSupportList().filter {
            (it.adapterId() ?: supportOwners[it]) == target.adapterId && it.botId() == target.botId && it.supportReceive(target.sourceId)
        }
        require(supports.size == 1) { "机器人目标不存在或不唯一:$target" }
        return PluginBotApi(supports.single().bot(target.sourceId, originalClass))
    }

}
