#!/bin/bash
# mkjar.sh <modules folder> <result>: the released Edge with the EnerOS modules built in
unset _JAVA_OPTIONS JAVA_TOOL_OPTIONS; set -e
W=/home/claude/work; M=$1; OUT=$2; B=$W/b-$(basename $OUT .jar); rm -rf $B; mkdir -p $B; export JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64
CP=$(ls $W/edgejar/jar/*.jar | tr '\n' ':')$(ls /usr/share/java/osgi.{cmpn,core,annotation}.jar | tr '\n' ':')
for m in quality clock limits control configstore modes log probe; do
 n=io.eneros.edge.$m; s=$M/$n/src; [ $m = probe ] && s=$W/probe/src
 mkdir -p $B/$n; $JAVA_HOME/bin/javac -nowarn -proc:none -d $B/$n -cp "$CP" $(find $s -name '*.java') 2>&1 | grep -v ^Note || true
 pk=$(cd $B/$n && find . -name '*.class' -printf '%h\n' | sort -u | sed 's#^\./##;s#/#.#g')
 { echo "-classpath: $B/$n,$(echo "$CP" | tr ':' '\n' | grep . | paste -sd,)"; echo "Bundle-SymbolicName: $n"; echo "Bundle-Version: 1.0.0"
   echo "Private-Package: $(echo "$pk" | grep -v '\.api$' | paste -sd,)"; a=$(echo "$pk" | grep '\.api$' | paste -sd, || true); [ -n "$a" ] && echo "Export-Package: $a"
   grep -s '^Bundle-Activator' $M/$n/bnd.bnd || true; echo "Import-Package: *"; echo "-noee: true"; } > $B/$n.bnd
 bnd buildx -o $B/$n.jar $B/$n.bnd > $B/$n.txt 2>&1 || true
 echo "$n $(unzip -l $B/$n.jar | grep -c 'OSGI-INF/.*xml')"; CP=$B/$n:$CP
done
python3 - $B $OUT <<'P'
import sys,zipfile,re
b,out=sys.argv[1:]; L={'configstore':11,'log':17,'clock':19,'control':19,'limits':19,'modes':19,'quality':19,'probe':20}
src=zipfile.ZipFile('/home/claude/work/openems-edge.jar'); z=zipfile.ZipFile(out,'w',zipfile.ZIP_DEFLATED)
for i in src.infolist():
    d=src.read(i.filename)
    if i.filename=='launcher.properties':
        t=d.decode(); ls=[]
        ver=re.search(r'Bundle-Version: (\S+)',zipfile.ZipFile('/home/claude/work/edgejar/jar/io.openems.edge.ess.core.jar').read('META-INF/MANIFEST.MF').decode()).group(1)
        for l in t.split('\n'):
            if l.startswith('launch.bundles='): l=l.replace('jar/io.openems.',','.join('jar/io.eneros.edge.%s.jar'%m for m in L)+',jar/io.openems.',1)
            if l.startswith('launch.runbundles.attrs='): l='launch.runbundles.attrs='+','.join(['io.eneros.edge.%s;version\\="1.0.0";startlevel\\=%d'%x for x in L.items()]+['io.openems.edge.ess.core;version\\="%s";startlevel\\=19'%ver])+','+l.split('=',1)[1]
            ls.append(l)
        d='\n'.join(ls+['felix.cm.pm=eneros','']).encode()
    z.writestr(i.filename,d)
for m in L: z.write('%s/io.eneros.edge.%s.jar'%(b,m),'jar/io.eneros.edge.%s.jar'%m)
z.close()
P
