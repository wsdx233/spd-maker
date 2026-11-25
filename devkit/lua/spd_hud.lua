---@class SpdHudFrame
---@field dt number Raw wall-clock frame interval, seconds
---@field frame_ms number Raw wall-clock frame interval, milliseconds
---@field fps number Instantaneous FPS from the current raw interval
---@field scene string Current scene simple name
---@field is_multiplayer boolean Native multiplayer presentation
---@field screen_w integer UI camera width
---@field screen_h integer UI camera height
---@field mem_used_mb number Java heap used, MiB
---@field mem_max_mb number Java heap maximum, MiB
---@field status_left number? Actual StatusPane left edge, when visible
---@field status_top number? Actual StatusPane top edge, when visible
---@field status_right number? Actual StatusPane right edge, when visible
---@field status_bottom number? Actual StatusPane bottom edge, when visible

---@class SpdHudDraw
---@field panel fun(x:number,y:number,w:number,h:number,argb:integer)
---@field rect fun(x:number,y:number,w:number,h:number,argb:integer)
---@field line fun(x1:number,y1:number,x2:number,y2:number,argb:integer)
---@field polyline fun(points:number[],argb:integer)
---@field text fun(x:number,y:number,text:string,size:integer,rgb:integer)

---@class SpdHudSpec
---@field layer 'global'|'gameplay'|nil
---@field on_frame fun(frame:SpdHudFrame)|nil
---@field on_draw fun(frame:SpdHudFrame,draw:SpdHudDraw)|nil

---Registers a draw-only client HUD. The declaration is portable; it never runs in a room peer VM.
---@param id string
---@param spec SpdHudSpec
function spd.hud(id, spec) end

spd.perf = {}

---@return number fps Instantaneous FPS; 0 before the first measured interval.
function spd.perf.fps() end

---@return number milliseconds
function spd.perf.frame_ms() end

---@return number bytes Used Java heap.
function spd.perf.memory_used() end

---@return number bytes Maximum Java heap.
function spd.perf.memory_max() end

---@return number milliseconds
function spd.perf.uptime_ms() end
