# setup.sh <run folder>: settings of Backend, listener and two Edges
set -e; cd /home/claude/chain/rig; . ./cfg.sh; T=$1; mkdir -p $T/{be,li,ea,eb}/{config,data}
j() { python3 -c "import json;d=json.load(open('$1'));print(d$2)"; }
L=$(j secrets.json "['login']"); A=$(j secrets.json "['audit']"); M=$(j secrets.json "['mgr']")
B=$T/be/config
cfg $B EnerOS.Directory -
cfg $B EnerOS.EdgeGate - 'port=I"8087"'
cfg $B EnerOS.Login - 'keycloakUrl="https://localhost:8444"' 'uiUrl="https://localhost:8443"' "clientSecret=\"$L\""
cfg $B EnerOS.Audit - 'keycloakUrl="https://localhost:8444"' "clientSecret=\"$A\""
cfg $B Edge.Manager - 'port=I"8083"' "secret=\"$M\"" 'metadata.target="(eneros.directory\=true)"'
cfg $B Ui.Websocket - 'port=I"8092"' 'requestLimit=I"500"' 'metadata.target="(eneros.directory\=true)"' 'jsonRpcRequestHandler.target="(eneros.permissioncheck\=true)"' 'userAuthenticationService.target="(eneros.login\=true)"' 'userAuthPasswordService.target="(eneros.login\=true)"'
cfg $B Timedata.Dummy -
cfg $T/li/config Backend.Edge.App - 'id="edges0"' 'uri="ws://localhost:8083"' 'port=I"8081"' "secret=\"$M\""
edge() { local C=$1 MB=$2 WS=$3 SITE=$4 K=$5
 c() { cfg $C "$1.$2" "$1" "id=\"$2\"" 'alias=""' 'enabled=B"true"' "${@:3}"; }
 cfg $C io.openems.edge.controller.api.backend.handler.RootRequestHandler - 'Handler.target="(eneros.versionguard\=true)"'
 cfg $C EnerOS.Log - "siteId=\"$SITE\""
 c Scheduler.AllAlphabetically scheduler0 'controllers.ids=[""]'
 c Controller.Debug.Log ctrlDebugLog0
 c Controller.Api.Websocket ctrlApiWebsocket0 "port=I\"$WS\""
 c Controller.Api.Backend ctrlBackend0 "apikey=\"$K\"" 'uri="wss://localhost:8445"'
 c Bridge.Modbus.Tcp modbus0 'ip="127.0.0.1"' "port=I\"$MB\""
 c Ess.SMA.SunnyIsland ess0 'modbus.id="modbus0"' 'modbusUnitId=I"3"' 'phase="L1"' 'capacity=I"10000"'
 c PV-Inverter.Huawei pvInverter0 'modbus.id="modbus0"' 'modbusUnitId=I"4"' 'readOnly=B"false"' 'maxApparentPower=I"10000"'
 c IO.KMtronic.4Port io0 'modbus.id="modbus0"' 'modbusUnitId=I"5"'
 c Controller.Ess.FixActivePower ctrlFix0 'ess.id="ess0"' 'mode="MANUAL_ON"' 'power=I"4500"'
 c Controller.PvInverter.FixPowerLimit ctrlPv0 'pvInverter.id="pvInverter0"' 'powerLimit=I"9500"'
 c EnerOS.Limit.Battery limitBattery0 'ess.id="ess0"' 'maxChargePower=I"3000"' 'maxDischargePower=I"3000"' 'minSoc=I"10"' 'maxSoc=I"90"'
 c EnerOS.Limit.Setpoint limitSetpoint0 'channel="pvInverter0/ActivePowerLimit"' 'lowerLimit=I"0"' 'upperLimit=I"8000"'
 c EnerOS.Limit.Trip limitTrip0 'tripChannels=["io0/Relay1"]' 'blockedChannels=["io0/Relay2"]' 'ess.ids=["ess0"]'
 c Timedata.InfluxDB influx0 'url="http://127.0.0.1:9"' 'org="-"' "apiKey=\"$6\"" 'bucket="db"' 'isReadOnly=B"true"'; }
edge $T/ea/config 1502 8085 site-a PLACEHOLDER $(openssl rand -hex 14 | tee $T/secret-a.txt)
edge $T/eb/config 1503 8086 site-b PLACEHOLDER $(openssl rand -hex 14 | tee $T/secret-b.txt)
