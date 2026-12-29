package io.github.muxue1230.mi.storage.bulk;

/**
 * 散料存量 + 结拱状态的最小模型。
 *
 * <p>存在的理由是把「守恒」写成可单测的东西：堵塞期间出料返回 0 且
 * {@link #stacks()} 不变；疏通后能出；任何操作序列下「存量 + 已出」恒定。</p>
 *
 * <p>这只是纯逻辑，不含方块/容量上限 —— 料仓（T2）再来按体积换算加容量。</p>
 */
public final class BulkStore {
    private final ArchState arch = new ArchState();
    private long stacks;

    public BulkStore() {
        this(0L);
    }

    public BulkStore(long initialStacks) {
        if (initialStacks < 0) {
            throw new IllegalArgumentException("初始存量不能为负: " + initialStacks);
        }
        this.stacks = initialStacks;
    }

    public long stacks() {
        return stacks;
    }

    public ArchState arch() {
        return arch;
    }

    /** 入库；返回入库后的存量。 */
    public long fill(long amount) {
        if (amount > 0) {
            stacks += amount;
        }
        return stacks;
    }

    /**
     * 出料。
     *
     * @return 实际出料量；堵塞时恒为 0（且存量不变）
     */
    public long discharge(long want) {
        if (want <= 0 || !arch.canDischarge()) {
            return 0L;
        }
        long taken = Math.min(want, stacks);
        stacks -= taken;
        return taken;
    }
}
