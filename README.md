
# convergo: GTFS/GTFS-RT to NeTEx/SIRI Converter

> **convergo** *(Latin, “I converge”)* — To come together from different directions so as to meet at a point; to tend to a common result.

The name **`convergo`** is an acronym for **Chimera cONVERter Gtfs to transmOdel**, reflecting its role in enabling *convergence* towards standard data models (NeTEx, SIRI) based on Transmodel and mandated by the European regulation. The use of the Latin word is chosen also to highlight the initial focus of the tool for the Italian profiles of [NeTEx](https://github.com/5Tsrl/netex-italian-profile) and [SIRI](https://github.com/5Tsrl/siri-italian-profile).

## Description

The conversion between mobility data formats is enabled by leveraging the open-source [Chimera](https://github.com/cefriel/chimera) solution (based on [Apache Camel](https://camel.apache.org/)), which adopts a low-code approach to data conversion. This method is fundamental as it decouples the definition of conversion rules from the software itself, significantly increasing scalability and maintainability. The Camel framework also facilitates integration, allowing the configuration of data integration pipelines by reusing existing components, reducing the need for ad-hoc development.

This approach has been applied to develop two key converters integrated into the same software component:

- GTFS → NeTEx (Italian Profile)
- GTFS-RT → SIRI (Italian Profile)

### Functionalities

The conversion functionalities are exposed by **`convergo`** through a set of APIs. For detailed API documentation, see [api_doc.yml](api_doc.yml).

**GTFS → NeTEx Conversion**

- _Asynchronous API_: Used due to the complexity of the process and potentially long processing times for GTFS feeds.

- _Functionality_: A dedicate API allows the user to start the process and configure the output. A second API allows monitoring the process status and, upon completion, provides a compressed package containing the converted NeTEx data.

- _Parameters_: The output of the conversion can be configured to generate a single file with all NeTEx Frames or multiple files organized by Frame type or service line.

- The converter combines `calendar.txt` and `calendar_dates.txt` by `service_id`. It also accepts feeds that define all service dates in `calendar_dates.txt`. See [Service calendars](#service-calendars).

**GTFS-RT → SIRI Conversion**

- _Synchronous API_: Chosen as the execution time is suitable for real-time transformation.

- _Functionality_: The converter exposes three endpoints that support the different functions of the Italian SIRI profile: Situation Exchange (SX), Vehicle Monitoring (VM), and Estimated Timetable (ET).

- _Parameters_: The output of the conversion can be configured to access static GTFS data together with the input GTFS-RT and enrich the generated SIRI output. **Note**: the enrichment of GTFS-RT feeds with GTFS data increases the latency.

### Mapping Rules

The mapping rules are based on the [Mapping Template Language (MTL)](https://github.com/cefriel/mapping-template/wiki/Mapping-Template-Language-(MTL)) and leverage a template-based approach based on [Apache Velocity](https://velocity.apache.org/). The following templates are defined and  located within the [templates](./src/main/resources/templates) folder:
- *netex.vm* (Template for GTFS to NeTEx conversion)
- *siri-vm.vm* (Template for GTFS-RT to SIRI Vehicle-Positioning conversion)
- *siri-et.vm* (Template for GTFS-RT to SIRI Trip-Updates conversion)
- *siri-sx.vm* (Template for GTFS-RT to SIRI Alerts conversion)

The component can be easily extended by implementing additional mapping rules or modifying the existing ones. For example, they can be modified to:
 - Ensure compatibility with NeTEx profiles different from the Italian one
 - Include management of other GTFS fields not currently handled
 
The flexibility of Camel pipelines also enables a customization of the existing pipelines (e.g., for the retrieval of data from additional data sources to execute the mapping).

## Build and Execution

### OpenMove fork

The [Compose file](./docker-compose.yaml) references the upstream 1.0 image. To use the changes in this fork, build the local image from the repository root. The [Dockerfile](./Dockerfile) runs the tests with Java 17 during the build.

```sh
revision=$(git rev-parse HEAD)
git archive "$revision" | docker build -t openmove/convergo:local \
  --label "org.opencontainers.image.revision=$revision" \
  --label org.opencontainers.image.source=https://github.com/openmove/convergo -
docker run --rm -p 127.0.0.1:8080:8080 -e TZ=Europe/Rome openmove/convergo:local
```

Place the GTFS tables at the root of `feed.zip`. You can upload it without creating a configuration file. Choose a stable feed name such as `city-bus` and reuse it for timetable updates.

```sh
curl -fsS -H 'Content-Type: application/octet-stream' --data-binary @feed.zip \
  http://127.0.0.1:8080/api/v1/convergo/gtfs/feed/upload/city-bus
```

Use the `details` value from the JSON response as the conversion ID. Poll `GET /api/v1/convergo/netex/{conversionId}` until the response changes from JSON to a ZIP archive. To split the output, append `?split=frames` or `?split=lines` to the upload URL.

### Manual build

Use JDK 17 or later and Maven 3.9.5 or later. Run `mvn clean verify` to compile the application, run the regression tests and build `target/convergo.jar`. Start the service with `java -jar target/convergo.jar`. The service looks for optional maps in `config/` under the working directory.

### Requirements

For the average case, it is recommended to use machines with at least 8GB of RAM to execute the converter. However, it is advisable to use machines with 16GB/32GB of RAM if processing large GTFS files. If used only to support a limited amount of GTFS-RT feeds, the converter can run smoothly with 4GB of RAM.

Please note that you may want to adjust the JVM memory directives for executing the JAR or the Docker container (default: `-Xmx8g`).

## Usage Notes

### Service calendars

Each service has a NeTEx `DayType` and a `UicOperatingPeriod` linked by a `DayTypeAssignment`. The first and last dates are inclusive. Each bit in `ValidDayBits` represents one date, with `1` for service and `0` for no service.

- A weekly rule applies only between its `start_date` and `end_date`. Dated additions and cancellations override the rule, including on the final day.
- A service defined only by additions runs on those dates alone. For example, additions on 6 and 8 January yield `101` for 6–8 January. A single addition yields `1`.
- Additions outside the weekly range extend the operating period. A daily service from 4–10 January with a cancellation on the 6th and additions on the 2nd and 12th yields `10110111101` for 2–12 January. The 3rd and 11th remain inactive. Cancellations alone never extend the period.

All documents in the ZIP share the earliest start and latest end across the service periods. In split output, resolve journey references against the calendar in `ServiceCalendarFrame.xml` for `split=frames` or `commons.xml` for `split=lines`.

### Supported GTFS data

The converter does not provide or contemplate the use of fields that are not defined in the specification provided by the [General Transit Feed Specification Reference](https://gtfs.org/documentation/schedule/reference/). It is therefore recommended to perform a pre-processing phase of GTFS feeds to evaluate their correctness through available validation tools such as:

- [MobilityData GTFS Validator](https://github.com/MobilityData/gtfs-validator)
- [MobilityData GTFS-RT Validator](https://github.com/MobilityData/gtfs-realtime-validator)

The current version of the converter considers and processes the following GTFS files:
- feed_info.txt 
- agency.txt
- stops.txt
- routes.txt
- trips.txt
- stop_times.txt
- calendar.txt
- calendar_dates.txt
- shapes.txt
- levels.txt
- transfers.txt
- pathways.txt 
- fare_attributes.txt (Fares L1)
- fare_rules.txt (Fares L1)

The information is mapped considering the levels 1, 2, 3 and 5 of the NeTEx Italian profile. For specific concepts (e.g., for the pathways.txt file), additional entities from NeTEx are used even if not specified in the NeTEx italian profile.

The current GTFS-RT messages are supported:
- TripUpdate
- VehiclePosition
- Alert

Additional notes:
- NeTEx uploads support single and multi-agency feeds with or without `feed_info.txt`.
- All `location_type` values in the `stops.txt` file are managed, mapped in NeTEx as Quay, StopPlace, StopPlaceEntrance, BoardingPosition, and PathJunction. However, some types are not directly supported by the Italian NeTEx profile.
- If not present, the `shape_dist_traveled` field in both the `stop_times.txt` and `shapes.txt` files is calculated using the haversine formula applied to the coordinates of consecutive points.

## Converter Configuration

### NeTEx uploads

The `{feed}` in the upload URL identifies the dataset. Use 1–200 ASCII letters, digits, underscores, hyphens or periods, with no leading period. Without a map, Convergo uses this name as `feed_id` and converts all lines. For example, uploading `city-bus` with agencies `A` and `B` produces operators `IT:Operator:city-bus:A` and `IT:Operator:city-bus:B`.

Convergo reads the operators from `agency.txt` and links each line and its journeys through `routes.txt`. A single agency can omit `agency_id`, in which case its ID defaults to `feed_id`. Routes may omit the reference when there is only one agency. With multiple agencies, each needs a unique ID and each route must reference one of them. Ambiguous references fail the conversion and appear in the status response.

The configured `timezone` applies to the whole dataset. Otherwise Convergo uses the common `agency_timezone` and reports a conversion error if the agencies disagree. If neither source supplies a timezone, Convergo uses `Europe/Rome`.

To supply a regional code, VAT numbers or other [overrides](./config/CONFIG.md), create one `config/map_<feed>.txt` per dataset. For Docker, add `-v "$PWD/config:/home/config:ro"` before the image name in the run command. An existing map must be readable and include `feed_id`. An invalid map fails the upload so a configuration error cannot silently change identifiers.

When upgrading, check the spelling and case of your feed names. A request for `TU` on a case-sensitive filesystem will use the defaults if only `map_tu.txt` exists. If you previously used the presence of a map to restrict uploads, apply those restrictions at the API boundary.

**SIRI** still requires a map with the corresponding GTFS-RT URL. Use the same map for related GTFS and GTFS-RT feeds to keep their identifiers aligned. Uploads without a map do not create a SIRI snapshot.

An example is made available in the [config](./config) folder for the Gruppo Torinese Trasporti (GTT). The corresponding GTFS file can be downloaded from [here](https://mobilitydatabase.org/feeds/gtfs/mdb-2687) to test the converter. Note that the provided configuration only generates the NeTEx output for a specific route to limit resource requirements, you can remove the `routeParameter` variable from the config to get the complete output.

### Converter Files

The converter stores its runtime files in `appFolder` under the working directory (`/home/appFolder` in Docker).

Each NeTEx upload gets a private directory under `netex/<feed>/`. Full conversions and both split modes read from that directory, even when requests use the same feed ID at the same time. A missing optional table, such as `calendar_dates.txt` or `fare_rules.txt`, stays absent for the whole conversion. The converter removes the working directory after completion or failure and keeps the finished ZIP for download.

The `log` folder contains `convergo.log`. Conversion failures are also recorded in `error/<date>/errors.txt`. The converter loads runtime copies of the templates from `templates/`. Leave these files in place while the service is running.

### Static GTFS data for SIRI

When calling a SIRI endpoint with `?gtfs=true`, a static feed in `appFolder/feeds/<feed_id>/` takes precedence. Use the lower-case `feed_id` from the map. For example, to keep SIRI on the current timetable while testing a future timetable for `tu`, mount the current tables with `-v "$PWD/current:/home/appFolder/feeds/tu:ro"`. NeTEx uploads leave these files unchanged.

The directory takes precedence as a whole, even if a table is missing. When upgrading from 1.0, check for files left by previous uploads in this directory. Move that directory aside while the service is stopped if you want to use upload-based enrichment.

Without a static directory, feeds configured with a GTFS-RT URL retain a snapshot of the latest successful upload under `appFolder/feeds/.siri/<feed>/`. Only `routes.txt`, `stops.txt`, `trips.txt` and `stop_times.txt` are retained for SIRI. A failed conversion or a late result from an earlier upload leaves the newer snapshot in place. NeTEx-only maps require no snapshot.

Run one converter process per writable data directory. Conversion status and synchronization of SIRI readers are local to the process.

## How to Contribute

Before contributing, carefully read, complete, and sign the [Contributor License Agreement](https://github.com/cefriel/contributing/blob/main/contributor-license-agreement.pdf).

Contributions to the repository must be made via a pull request. It is preferable to discuss any modifications or problems encountered with the repository owners beforehand.

## License

Licensed under the EUPL (European Union Public Licence) v1.2, you may not use the content of this repository except in compliance with the License. You may obtain a copy of the License at

```
https://eupl.eu/
```
