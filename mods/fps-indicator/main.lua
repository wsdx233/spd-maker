local stats = spd.include("stats.lua").new(2048, 3000)
local max, min, floor, ceil, format = math.max, math.min, math.floor, math.ceil, string.format
local GREEN, AMBER, RED = 0x88df9b, 0xffcb70, 0xff787b
local BG, GRID, WHITE, MUTED = 0xe3181922, 0x88615b6b, 0xf4e8cf, 0xafafbf
local GOOD, SLOW = 1000 / 60, 1000 / 30
local WIDTH, HEIGHT, GAP, COLUMNS = 126, 68, 3, 96
local buckets, points, colors = {}, {}, {}
local count, scale, currentColor = 0, SLOW, WHITE
local headline, frameTime, avgFps, rangeFps, detailMs, legend
local refresh, lastX, lastY, lastWidth = 0

local function quality(ms)
    if ms <= GOOD + 0.01 then return GREEN end
    if ms <= SLOW + 0.01 then return AMBER end
    return RED
end

local function yAt(ms, bottom)
    return bottom - 19 * min(ms / scale, 1)
end

local function update(x, y, width)
    local current, avg, fastest, slowest, tail = stats:summary()
    if current > 0 then
        headline = format("FPS %.1f", 1000 / current)
        frameTime = format("%.1f ms", current)
        avgFps = format("AVG %.1f   1%% LOW %.1f", 1000 / avg, 1000 / tail)
        rangeFps = format("MIN %.1f   MAX %.1f", 1000 / slowest, 1000 / fastest)
        detailMs = format("MS A %.1f / L %.1f / H %.1f", avg, fastest, slowest)
        currentColor = quality(current)
    else
        headline, frameTime, avgFps = "FPS --", "-- ms", "AVG --   1% LOW --"
        rangeFps, detailMs, currentColor = "MIN --   MAX --", "MS A -- / L -- / H --", MUTED
    end
    scale = max(SLOW, min(100, ceil(slowest)))
    legend = format("3s FRAME TIME  /  %.0f ms", scale)
    stats:bucketize(buckets, COLUMNS)
    local prevCount = count
    count = 0
    for col = 1, COLUMNS do
        local ms = buckets[col]
        if ms > 0 then
            count = count + 1
            points[count * 2 - 1] = x + 5 + (col - 1) * (width - 10) / (COLUMNS - 1)
            points[count * 2] = yAt(ms, y + HEIGHT - 4)
            colors[count] = quality(ms)
        end
    end
    for i = count * 2 + 1, prevCount * 2 do points[i] = nil end
end

spd.on("scene_created", function(event)
    if event.scene_name ~= "GameScene" then
        stats:clear()
        refresh = 0
    end
end)

spd.hud("frametime", {
    layer = "gameplay",
    on_draw = function(frame, draw)
        local ms = frame.frame_ms
        if ms > 0 then stats:push(ms) else stats:clear(); refresh = 0 end
        if not frame.status_bottom then return end

        local x = max(1, frame.status_left + GAP)
        local width = min(WIDTH, frame.screen_w - x - GAP)
        if width < 102 then return end
        local y = frame.status_bottom + GAP
        if y + HEIGHT > frame.screen_h - GAP then
            -- Vanilla's large/desktop UI puts the actual StatusPane at the bottom edge.
            y = frame.status_top - HEIGHT - GAP
        end
        if y < GAP then return end
        refresh = refresh - ms
        if refresh <= 0 or x ~= lastX or y ~= lastY or width ~= lastWidth then
            update(x, y, width)
            refresh, lastX, lastY, lastWidth = 250, x, y, width
        end

        draw.panel(x, y, width, HEIGHT, BG)
        draw.rect(x, y, 1, 13, 0xff000000 + currentColor)
        draw.text(x + 4, y + 3, headline, 8, currentColor)
        draw.text(x + width - 40, y + 4, frameTime, 7, WHITE)
        draw.text(x + 4, y + 14, avgFps, 6, WHITE)
        draw.text(x + 4, y + 21, rangeFps, 6, WHITE)
        draw.text(x + 4, y + 28, detailMs, 6, MUTED)
        draw.text(x + 4, y + 35, legend, 6, MUTED)

        local bottom = y + HEIGHT - 4
        local left, right = x + 4, x + width - 4
        draw.rect(left, bottom - 20, right - left, 21, 0xd00d0f17)
        draw.line(left, yAt(GOOD, bottom), right, yAt(GOOD, bottom), GRID)
        draw.line(left, yAt(SLOW, bottom), right, yAt(SLOW, bottom), GRID)
        draw.line(left, bottom, right, bottom, GRID)
        if count == 1 then
            draw.rect(points[1], points[2], 1, 1, 0xff000000 + colors[1])
        elseif count > 1 then
            draw.polyline(points, 0xff000000 + GREEN)
            for i = 2, count do
                local shade = colors[i]
                if colors[i - 1] == RED then shade = RED
                elseif shade == GREEN then shade = colors[i - 1] end
                if shade ~= GREEN then
                    draw.line(points[i * 2 - 3], points[i * 2 - 2], points[i * 2 - 1], points[i * 2], 0xff000000 + shade)
                end
            end
        end
    end,
})
