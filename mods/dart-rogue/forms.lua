local java = spd.java
local ModRuntime = java.import('dev.spdmaker.api.ModRuntime')
local Content = java.import('dev.spdmaker.bridge.ContentBundles')
local VanillaIds = java.import('dev.spdmaker.bridge.VanillaIds')

local M = {default = 'throwing_knife'}
local forms, donors = {}, {}

-- Each texture is the original item atlas rectangle, darkened without changing alpha or size.
-- Use the existing item sprite registry for both the inventory icon and the flying missile.
for _, id in ipairs({
    'throwing_spike', 'throwing_knife', 'throwing_stone', 'fishing_spear', 'shuriken',
    'throwing_club', 'throwing_spear', 'bolas', 'kunai', 'javelin', 'tomahawk',
    'heavy_boomerang', 'trident', 'throwing_hammer', 'force_cube',
    'dart', 'rot_dart', 'incendiary_dart', 'adrenaline_dart', 'healing_dart', 'chilling_dart',
    'shocking_dart', 'poison_dart', 'cleansing_dart', 'paralytic_dart', 'holy_dart',
    'displacing_dart', 'blinding_dart',
}) do
    local donor = 'vanilla:' .. id
    forms[id] = {donor = donor, art = 'dart_rogue:ink_' .. id}
    donors[donor] = id
    spd.item('ink_' .. id, {texture = 'art/' .. id .. '.png'})
end

function M.valid(id)
    return forms[id] ~= nil
end

function M.donor(item)
    return donors[VanillaIds.id(item)]
end

function M.image(id)
    return ModRuntime.sprites():item(forms[id].art).imageId
end

function M.new(id)
    return Content.newItem(forms[id].donor)
end

function M.preview(id)
    local form = forms[id]
    if not form.preview then form.preview = M.new(id) end
    return form.preview
end

return M
