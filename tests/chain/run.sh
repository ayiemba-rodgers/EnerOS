# run.sh <run folder> be|li|ea|eb|sims ; stop.sh uses the data folder in the command line
cd /home/claude/chain/rig; T=$1; W=$2; export JAVA_TOOL_OPTIONS=
TS="-Djavax.net.ssl.trustStore=/home/claude/chain/rig/tls/trust.p12 -Djavax.net.ssl.trustStorePassword=changeit -Djavax.net.ssl.trustStoreType=PKCS12"
case $W in be) J=eneros-backend P=8079;; li) J=eneros-backend-edge P=8078;; ea) J=eneros-edge P=8080;; eb) J=eneros-edge P=8090;;
sims) nohup python3 sim.py 1502 1602 $T/writes-a.txt > $T/sima.txt 2>&1 & nohup python3 sim.py 1503 1603 $T/writes-b.txt > $T/simb.txt 2>&1 & exit;; esac
cd $T/$W; nohup java -Xmx700m $TS -Dorg.osgi.framework.storage=$T/$W/cache -Dfelix.cm.dir=$T/$W/config -Dopenems.data.dir=$T/$W/data -Dorg.osgi.service.http.port=$P -Dorg.apache.felix.http.host=127.0.0.1 -jar /home/claude/chain/bin/$J.jar >> $T/$W/out.txt 2>&1 &
