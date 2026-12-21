<?php

return json_decode(file_get_contents(resource_path('client-cosmetics.json')), true, 512, JSON_THROW_ON_ERROR);
