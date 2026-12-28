#!/usr/bin/env bash
# Turns a uPortal checkout from the javax to the jakarta namespace, in place.
#
# Usage: uPortal-tools/jakarta-rename/rename.sh [checkout]   (default: the current directory)
#
# It edits the files that git tracks. rules.tsv lists what it renames and in which files, and
# exclude.txt the paths and lines it leaves alone. A second run changes nothing. It renames names
# only: the library versions and the API changes come after it, by hand. It sorts an import block
# again when the block was sorted before, because "jakarta" sorts ahead of "java".
# It prints how often each rule matched, and in how many files.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
cd "${1:-.}"
root=$(git rev-parse --show-toplevel)
cd "$root"
git ls-files -z | perl -0 -e '
use strict;
use warnings;
my ($rulesFile, $excludeFile) = splice(@ARGV, 0, 2);
sub lines { my ($f) = @_; local $/ = "\n"; open(my $in, "<", $f) or die "$f: $!"; my @l = grep { !/^\s*(#|$)/ } <$in>; chomp @l; return @l }
my (@rules, @paths, @keep);
for (lines($rulesFile)) {
    my ($files, $from, $to) = split /\t+/;
    die "rules.tsv: bad line: $_\n" unless defined $to;
    push @rules, { files => qr/$files/, from => qr/$from/, to => $to, text => $from, n => 0, f => 0 };
}
for (lines($excludeFile)) {
    if (/^path\s+(.*)/) { push @paths, qr/$1/ }
    elsif (/^line\s+(\S+)\s+(.*)/) { push @keep, [ qr/$1/, qr/$2/ ] }
    else { die "exclude.txt: bad line: $_\n" }
}
sub name { my ($l) = @_; $l =~ /^import\s+(?:static\s+)?([^;\s]+)/ ? $1 : "" }
sub sorted { my @n = map { name($_) } @_; for (1 .. $#n) { return 0 if $n[$_ - 1] gt $n[$_] } return 1 }
my $changed = 0;
FILE: while (my $path = <STDIN>) {
    chomp $path;
    next if -l $path || !-f $path;
    for (@paths) { next FILE if $path =~ $_ }
    my @rs = grep { $path =~ $_->{files} } @rules or next;
    my @ks = map { $_->[1] } grep { $path =~ $_->[0] } @keep;
    local $/ = "\n";
    open(my $in, "<:raw", $path) or die "$path: $!";
    my @old = <$in>;
    close $in;
    my @new;
    my %hit;
    LINE: for my $old (@old) {
        my $line = $old;
        for (@ks) { if ($line =~ $_) { push @new, $line; next LINE } }
        for my $r (@rs) {
            my $n = 0;
            $line =~ s{$r->{from}}{
                $n++;
                my @g = (undef, $1, $2, $3);
                (my $t = $r->{to}) =~ s<\$([123])><defined $g[$1] ? $g[$1] : "">ge;
                $t
            }gex;
            $r->{n} += $n;
            $hit{$r->{text}} = $r if $n;
        }
        push @new, $line;
    }
    next if join("", @old) eq join("", @new);
    if ($path =~ /\.(java|groovy)$/) {
        for (my $i = 0; $i < @old; $i++) {
            next unless $old[$i] =~ /^import\s/;
            my $static = $old[$i] =~ /^import\s+static/ ? 1 : 0;
            my $j = $i;
            $j++ while $j + 1 < @old && $old[$j + 1] =~ /^import\s/ && ($old[$j + 1] =~ /^import\s+static/ ? 1 : 0) == $static;
            if (sorted(@old[$i .. $j])) { @new[$i .. $j] = sort { name($a) cmp name($b) } @new[$i .. $j] }
            $i = $j;
        }
    }
    $_->{f}++ for values %hit;
    open(my $out, ">:raw", $path) or die "$path: $!";
    print $out @new;
    close $out;
    $changed++;
}
printf "%6d in %4d files  %s\n", $_->{n}, $_->{f}, $_->{text} for grep { $_->{n} } @rules;
print "$changed files changed\n";
' "$here/rules.tsv" "$here/exclude.txt"
