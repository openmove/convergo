# Config Map Variables Reference

For NeTEx, the map is optional. For example, an upload to `/gtfs/feed/upload/tu` uses `tu` as its feed ID when `config/map_tu.txt` is absent. The upload reads the agencies from `agency.txt` and leaves the configuration directory untouched.

To override the defaults, create `config/map_tu.txt` in UTF-8 without a byte order mark. Write one `key:value` pair per line, as in [map_gtt.txt](./map_gtt.txt). Start the value immediately after the first colon. For NeTEx, blank lines and lines beginning with `#` are ignored. An unreadable map, a malformed entry, a duplicate key or a missing `feed_id` causes an upload error.

SIRI requires a map with `feed_id` and a URL for each requested service (`gtfs_url_vehicle`, `gtfs_url_trip_update` or `gtfs_url_alert`).

### Required in a map

| Variable | Type | Description | Example Value |
|----------|------|-------------|---------------|
| `feed_id` | String | Unique identifier for the feed | `"operator_123"` |

### Essential Configuration

| Variable | Type | Default | Description |
|----------|------|---------|-------------|
| `country_code` | String | `IT` | Country code (ISO 3166-1 alpha-2) used to construct identifiers | `"IT"` |
| `local_code` | String | *null* | Local/regional code (recommended usage of NUTS codes) concatenated with `{country_code}` for identifiers. It is possible to provide a specific value or the name of the Italian region (automatically mapped to the corresponding NUTS code). | `"lazio"` |
| `participant_ref` | String | `{country_code}:{local_code}-RAP` | NeTEx participant, e.g. `IT-RAP` when no local code is supplied |
| `description` | String | `{participant_ref} - NeTEx Italian Profile` | Description for the NeTEx dataset |
| `timezone` | String | `agency_timezone`, then `Europe/Rome` | NeTEx timezone and validity offsets. Conflicting agency timezones cause an error unless this override is set. |

Each agency in `agency.txt` can have its own overrides. A single agency without an ID uses `feed_id`. Convergo leaves the regional code unset and uses agency IDs as technical identifiers unless you supply these values.

| Variable | Type | Default | Description |
|----------|------|---------|-------------|
| `{agency_id}_vat` | String | `{agency.agency_id}` | VAT number for the agency. It is used as technical identifier to compose the identifiers. |
| `{agency_id}_organisation_type` | String | `"operator"` | Value used for the `OrganisationType` field in the `Operator` entity in NeTEx. Should be one of the values in the enum specified in the NeTEx Italian profile. |

### Codespace Configuration

| Variable | Type | Default | Description |
|----------|------|---------|-------------|
| `codespace_id` | String | `"ita"` | Codespace identifier |
| `codespace_xmlns` | String | `"ita"` | XML namespace for codespace |
| `codespace_xmlns_url` | String | `"http://www.ita.it"` | URL for XML namespace |
| `codespace_description` | String | `"Profilo Italiano"` | Description of the codespace |

### Additional Configuration

| Variable | Type | Default | Description |
|----------|------|---------|-------------|
| `service_calendar_name` | String  | `"Service Calendar"` | Name for the service calendar in NeTEx |
| `other_type` | String | `"other"` | Default type for undefined elements |

### NeTEx Filter Variables

These variables control which data are added to the NeTEx output. They follow a different naming convention because are used by the converter at runtime but are not intended to be provided as a static configuration.

| Variable | Type | Default | Description |
|----------|------|---------|-------------|
| `addServiceCalendarFrame` | String | `"true"` | Include ServiceCalendarFrame (set to "false" to exclude) |
| `addResourceFrame` | String | `"true"` | Include ResourceFrame (set to "false" to exclude) |
| `addSiteFrame` | String | `"true"` | Include SiteFrame (set to "false" to exclude) |
| `addServiceFrame` | String | `"true"` | Include ServiceFrame (set to "false" to exclude) |
| `addTimeTableFrame` | String | `"true"` | Include TimetableFrame (set to "false" to exclude) |
| `addFareFrame` | String | `"true"` | Include FareFrame (set to "false" to exclude) |
| `routeParameter` | String | - | Optional route filter parameter (`route_id`) to obtain only data for a specific route |

### Version Control Variables

All version variables default to `"any"` for NeTEx (versions are not used for SIRI). It is possible to specify different versions for NeTEx elements using the following variables:

- `general_frame_type_of_frame_version`
- `service_calendar_frame_version`
- `service_calendar_type_of_frame_version`
- `site_frame_version`
- `site_frame_type_of_frame_ref_version`
- `line_offer_composite_frame_version`
- `line_offer_type_of_frame_ref_version`
- `resource_frame_version`
- `service_frame_version`
- `timetable_frame_version`
- `timetable_frame_type_frame_ref_version`
- `fare_frame_version`
- `service_calendar_version`
- `day_type_version`
- `operating_period_version`
- `day_type_assignment_version`
- `day_type_ref_version`
- `authority_version`
- `operator_version`
- `operator_ref_version`
- `stop_place_version`
- `stop_place_quay_version`
- `stop_place_quay_lever_version`
- `scheduled_stop_point_version`
- `scheduled_stop_point_ref_version`
- `tariff_zone_version`
- `route_version`
- `line_version`
- `service_link_version`
- `service_journey_pattern_version`
- `service_journey_pattern_ref_version`
- `service_journey_version`
- `service_journey_interchange_version`
- `stop_point_in_journey_pattern_version`
- `stop_point_service_journey_pattern_ref_version`
- `timetabled_passing_time_version`
- `stop_assign_passenger_stop_assign_version`
- `tariff_version`
- `fare_structure_element_version`
- `fare_structure_element_price_version`
- `distance_matrix_element_version`
- `validable_element_version`
- `usage_validity_period_version`
- `fare_table_version`
- `preassigned_fare_product_version`
- `distribution_channel_version`
- `resource_frame_type_of_frame_version`
- `service_frame_type_frame_ref_version`
- `accessibility_assessment_version`
