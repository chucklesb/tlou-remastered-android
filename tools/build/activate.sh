# Sourced by env.sh and build.sh. Activates a conda prefix without `micromamba shell hook`,
# which rejects nixpkgs' wrapped micromamba ("filename must be mamba or micromamba").
# Activation is PATH + CONDA_PREFIX + the prefix's activate.d scripts (conda compilers set
# CC/CXX/flags there), which is what CI's micromamba activation does.
tlou_activate() {
  local prefix=$1 f
  export CONDA_PREFIX=$prefix
  export PATH=$prefix/bin:$PATH
  set +u # activate.d scripts reference optional variables
  for f in "$prefix"/etc/conda/activate.d/*.sh; do
    [[ -f $f ]] && . "$f"
  done
  set -u
}
