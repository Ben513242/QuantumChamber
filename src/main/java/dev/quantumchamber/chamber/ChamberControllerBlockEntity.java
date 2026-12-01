package dev.quantumchamber.chamber;

import dev.quantumchamber.registry.ModBlockEntities;
import java.util.UUID;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.util.math.BlockPos;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class ChamberControllerBlockEntity extends BlockEntity implements ChamberControllerPort {
    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber");
    private UUID chamberUuid;
    private ChamberInstanceKind instanceKind = ChamberInstanceKind.ORIGIN;
    private ChamberState state = ChamberState.INVALID;
    private boolean wasPowered;
    private boolean powerInitialized;
    // 門交易無法完整復原時，持久化禁止新啟動；僅成功整面門交易解除。
    private boolean activationBlocked;
    private boolean candidateRetryRequiresLow;

    public boolean candidateRetryRequiresLow() { return candidateRetryRequiresLow; }
    /**
     * ORIGIN（A）：只供已核exact session owner的未知preset拒絕；不替代一般故障旗標。
     * PROJECTION（入口 B，M7 T7-1）：沿用為「要玩家重新開關門才重試」的重試記號——session manager 在 HOME 入場的 START_CHECK 受理時設、不是因 B 斷電而結束時再設。
     */
    public void requireCandidateRetryLow() {
        if(!candidateRetryRequiresLow){candidateRetryRequiresLow=true;markDirty();}
    }
    /**
     * ORIGIN（A）：僅供供電協調在核實實際LOW後清除。
     * PROJECTION（入口 B，M7 T7-1）：供電協調在實際 LOW 時清、checked ARMING 之後經 {@code ChamberPowerCoordinator.releaseEntryRetry} 清、玩家親手關門時由門 adapter 清。
     */
    void clearCandidateRetryRequiresLow() {
        if(candidateRetryRequiresLow){candidateRetryRequiresLow=false;markDirty();}
    }
    /**
     * M7 spec v1.6 A 的 latch（NBT {@code RearmRequiresPlayerClose}，缺 key 讀成 false）：為真時這座艙不開始新 session，要有玩家親手關門一次才再出發。
     * 斷電、停用、重啟、{@code /reload}、區塊卸載與系統改門都不清除。
     */
    private boolean rearmRequiresPlayerClose;

    public boolean rearmRequiresPlayerClose() { return rearmRequiresPlayerClose; }
    /** 只供 collapse owner 在上鎖事件（spec v1.6 A）呼叫：終局確認之後、系統改門之前。 */
    public void requireRearmPlayerClose() {
        if(!rearmRequiresPlayerClose){rearmRequiresPlayerClose=true;markDirty();}
    }
    /** 只供 chamber package 的玩家關門路徑（{@code WorldChamberDoorAdapter}）在整面門由開切成關、延後刷新之前清除。 */
    void clearRearmRequiresPlayerClose() {
        if(rearmRequiresPlayerClose){rearmRequiresPlayerClose=false;markDirty();}
    }
    // 每次 runtime load 都重新標記；不能隨 NBT 跨載入保存。
    private boolean loadSyncPending;
    /**
     * R2 M5（M5 spec §10.7 :634）：目前的 ARMED 是上一次協調由 {@code start} 回 ARMED_ONLY／STARTED 留下的（M1.2：持續高電位不重複啟動），只由
     * {@link ChamberPowerCoordinator#reconcile} 經 {@code SessionActions} 讀寫。不寫入 NBT：block entity 重新建立（重啟、chunk 重新載入、同一個 JVM 內重開 server）之後是 false，
     * 存下的 ARMED 一律重新評估。F6-0 由 {@code ChamberPowerCoordinator} 整個 JVM 共用的 static 集合移到這裡（F5-2 spec S-M2、quality）。
     */
    private boolean heldByStart;

    public void markLoadSyncPending() {
        loadSyncPending = true;
    }

    boolean loadSyncPending() {
        return loadSyncPending;
    }

    boolean consumeLoadSyncPending() {
        boolean pending = loadSyncPending;
        loadSyncPending = false;
        return pending;
    }

    public ChamberControllerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.CHAMBER_CONTROLLER, pos, state);
    }

    public UUID chamberUuid() {
        return chamberUuid;
    }

    public void setChamberUuid(UUID chamberUuid) {
        this.chamberUuid = chamberUuid;
    }

    public ChamberInstanceKind instanceKind() {
        return instanceKind;
    }

    public void setInstanceKind(ChamberInstanceKind instanceKind) {
        this.instanceKind = instanceKind;
    }

    public ChamberState chamberState() {
        return state;
    }

    public void setChamberState(ChamberState state) {
        this.state = state;
    }

    @Override
    public boolean wasPowered() {
        return wasPowered;
    }

    @Override
    public void setWasPowered(boolean wasPowered) {
        this.wasPowered = wasPowered;
    }

    @Override
    public boolean powerInitialized() {
        return powerInitialized;
    }

    @Override
    public void setPowerInitialized(boolean powerInitialized) {
        this.powerInitialized = powerInitialized;
    }

    public boolean activationBlocked() {
        return activationBlocked;
    }

    void setActivationBlocked(boolean blocked) {
        if (activationBlocked == blocked) return;
        activationBlocked = blocked;
        markDirty();
    }

    /** R2 M5 的記號（見欄位說明）；不寫入 NBT。 */
    boolean heldByStart() {
        return heldByStart;
    }

    /** 寫回 R2 M5 的記號；不寫入 NBT，所以不 {@code markDirty}。 */
    void setHeldByStart(boolean held) {
        heldByStart = held;
    }

    @Override
    protected void readNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registryLookup) {
        super.readNbt(nbt, registryLookup);
        chamberUuid = nbt.containsUuid("ChamberUuid") ? nbt.getUuid("ChamberUuid") : null;
        instanceKind = enumValue(nbt.getString("InstanceKind"), ChamberInstanceKind.ORIGIN, "InstanceKind");
        state = enumValue(nbt.getString("ChamberState"), ChamberState.INVALID, "ChamberState");
        wasPowered = nbt.getBoolean("WasPowered");
        powerInitialized = nbt.getBoolean("PowerInitialized");
        activationBlocked = nbt.getBoolean("ActivationBlocked");
        candidateRetryRequiresLow = nbt.getBoolean("CandidateRetryRequiresLow");
        rearmRequiresPlayerClose = nbt.getBoolean("RearmRequiresPlayerClose");
    }

    @Override
    protected void writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registryLookup) {
        super.writeNbt(nbt, registryLookup);
        if (chamberUuid != null) nbt.putUuid("ChamberUuid", chamberUuid);
        nbt.putString("InstanceKind", instanceKind.name());
        nbt.putString("ChamberState", state.name());
        nbt.putBoolean("WasPowered", wasPowered);
        nbt.putBoolean("PowerInitialized", powerInitialized);
        nbt.putBoolean("ActivationBlocked", activationBlocked);
        nbt.putBoolean("CandidateRetryRequiresLow",candidateRetryRequiresLow);
        nbt.putBoolean("RearmRequiresPlayerClose",rearmRequiresPlayerClose);
    }

    private static <E extends Enum<E>> E enumValue(String value, E fallback, String key) {
        if (value == null || value.isEmpty()) return fallback;
        try {
            @SuppressWarnings("unchecked")
            Class<E> type = (Class<E>) fallback.getDeclaringClass();
            return Enum.valueOf(type, value);
        } catch (IllegalArgumentException exception) {
            LOGGER.warn("Invalid {} '{}' in chamber controller NBT; using {}", key, value, fallback);
            return fallback;
        }
    }
}
