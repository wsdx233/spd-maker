-- Raw frame intervals in a bounded, elapsed-time window. All scratch tables are reused.
local stats = {}
local methods = {}

function stats.new(capacity, window)
    return setmetatable({capacity=capacity, window=window, frames={}, tail={},
        first=1, count=0, elapsed=0}, {__index=methods})
end

function methods:clear()
    self.first, self.count, self.elapsed = 1, 0, 0
end

local function drop(self)
    self.elapsed = self.elapsed - self.frames[self.first]
    self.first = self.first % self.capacity + 1
    self.count = self.count - 1
end

function methods:push(ms)
    if not (ms > 0 and ms < math.huge) then return end
    if self.count == self.capacity then drop(self) end
    self.frames[(self.first + self.count - 1) % self.capacity + 1] = ms
    self.count, self.elapsed = self.count + 1, self.elapsed + ms
    -- Retain a frame overlapping the start of the window (including a single long stall).
    while self.count > 1 and self.elapsed - self.frames[self.first] >= self.window do drop(self) end
end

function methods:summary()
    if self.count == 0 then return 0, 0, 0, 0, 0 end
    local fastest, slowest = math.huge, 0
    local keep, size = math.ceil(self.count / 100), 0
    local tail = self.tail  -- min-heap containing the ceil(N/100) slowest intervals
    for i = 0, self.count - 1 do
        local ms = self.frames[(self.first + i - 1) % self.capacity + 1]
        fastest, slowest = math.min(fastest, ms), math.max(slowest, ms)
        if size < keep then
            size = size + 1
            local pos = size
            while pos > 1 do
                local parent = math.floor(pos / 2)
                if tail[parent] <= ms then break end
                tail[pos], pos = tail[parent], parent
            end
            tail[pos] = ms
        elseif ms > tail[1] then
            local pos = 1
            while pos * 2 <= size do
                local child = pos * 2
                if child < size and tail[child + 1] < tail[child] then child = child + 1 end
                if tail[child] >= ms then break end
                tail[pos], pos = tail[child], child
            end
            tail[pos] = ms
        end
    end
    local total = 0
    for i = 1, size do total = total + tail[i] end
    local current = self.frames[(self.first + self.count - 2) % self.capacity + 1]
    return current, self.elapsed / self.count, fastest, slowest, total / size
end

-- At most one worst frame per graph column, so a dropped frame doesn't vanish when
-- several intervals map to the same pixel. X is elapsed wall time, not frame count.
function methods:bucketize(out, columns)
    for i = 1, columns do out[i] = 0 end
    local remaining = self.elapsed
    for i = 0, self.count - 1 do
        local ms = self.frames[(self.first + i - 1) % self.capacity + 1]
        remaining = math.max(0, remaining - ms)
        local col = math.max(1, columns - math.floor(remaining * columns / self.window))
        out[col] = math.max(out[col], ms)
    end
end

return stats
